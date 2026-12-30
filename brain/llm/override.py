"""Fournisseur de modèle choisi pour une requête (SF-29, lot 5).

Le serveur Atlas transmet la sélection de l'agence (ou de la plateforme) dans des en-têtes
internes ``X-LLM-*``. Un middleware ASGI la place dans un contexte propre à la requête, puis le
remet à vide à la fin : le brain ne garde rien d'une requête à l'autre.

Règle : quand une sélection est donnée, seul son moteur est utilisé. Aucun repli vers les
variables du serveur ni vers une autre clé (EX-IAF-004). La clé n'est jamais journalisée ni
recopiée dans un message d'erreur.
"""

from __future__ import annotations

import asyncio
import contextvars
import ipaddress
import json
import secrets
import socket
import time
from dataclasses import dataclass, field
from urllib.parse import urlparse

PROVIDERS = {"anthropic", "openai", "openai_compatible", "cerebras", "mistral"}
# Les deux fournisseurs compatibles OpenAI partagent le moteur « openai » : seule l'adresse change.
ENGINE_BY_PROVIDER = {
    "anthropic": "anthropic",
    "openai": "openai",
    "openai_compatible": "openai",
    # Même protocole, mais ses propres règles (schémas, photos) : voir cerebras_client.
    "cerebras": "cerebras",
    # Adresse européenne fixe : voir llm/mistral.py.
    "mistral": "mistral",
}
OPENAI_FAMILY = {"openai", "openai_compatible"}
REDACTED = "***"

_current: contextvars.ContextVar["Override | None"] = contextvars.ContextVar("llm_override", default=None)


# Échec durable signalé au serveur Atlas ; un dictionnaire par requête, partagé avec ses tâches filles.
_failure: contextvars.ContextVar["dict | None"] = contextvars.ContextVar("llm_failure", default=None)
FAILURE_HEADER = b"x-llm-failure"

# Accord du serveur Atlas pour cette requête (agence qui a allumé l'IA) ; refus par défaut.
_allowed: contextvars.ContextVar[bool] = contextvars.ContextVar("llm_allowed", default=False)
# Mesure des appels de la requête, renvoyée au serveur Atlas qui tient le journal. Jamais de contenu.
_usage: contextvars.ContextVar["dict | None"] = contextvars.ContextVar("llm_usage", default=None)
USAGE_HEADER = b"x-llm-usage"

# Niveau d'intelligence demandé par le serveur Atlas selon le niveau de l'agence (grille du
# 2026-12-29) : FAST, ADVANCED ou ADVANCED_DEEP. Jamais envoyé avec la clé d'une agence.
TIERS = {"FAST", "ADVANCED", "ADVANCED_DEEP"}
_tier: contextvars.ContextVar[str] = contextvars.ContextVar("llm_tier", default="FAST")


class LlmOverrideError(Exception):
    """Sélection refusée (fournisseur inconnu, adresse interdite). Le message ne contient pas la clé."""

    def __init__(self, code: str, message: str):
        super().__init__(message)
        self.code = code
        self.message = message


@dataclass(frozen=True)
class Override:
    provider: str
    model: str | None = None
    base_url: str | None = None
    api_key: str = field(default="", repr=False)

    def engine_name(self) -> str:
        return ENGINE_BY_PROVIDER[self.provider]

    def model_or(self, default: str) -> str:
        return self.model or default


def current() -> Override | None:
    """La sélection de la requête en cours, ou ``None`` (variables du serveur)."""
    return _current.get()


def engine_override() -> str | None:
    """Le seul moteur autorisé par la sélection de la requête, ou ``None``."""
    ov = _current.get()
    return ov.engine_name() if ov is not None else None


def openai_client(timeout: float | None = None, max_retries: int | None = None):
    """Client OpenAI pour la requête : celui de la sélection, sinon celui du serveur."""
    from openai import AsyncOpenAI  # noqa: PLC0415 (moteur optionnel)

    from config import settings  # noqa: PLC0415

    kwargs: dict = {"timeout": timeout, "max_retries": max_retries if max_retries is not None else 1}
    ov = _current.get()
    if ov is not None and ov.provider in OPENAI_FAMILY:
        kwargs["api_key"] = ov.api_key
        if ov.base_url:
            kwargs["base_url"] = ov.base_url
    else:
        kwargs["api_key"] = settings.openai_api_key
    if ov is not None and ov.base_url:
        # L'adresse a été contrôlée : une redirection pourrait mener au réseau interne.
        from openai import DefaultAsyncHttpxClient  # noqa: PLC0415

        kwargs["http_client"] = DefaultAsyncHttpxClient(follow_redirects=False)
    return AsyncOpenAI(**{k: v for k, v in kwargs.items() if v is not None})


def openai_options(temperature: float) -> dict:
    """Réglages facultatifs : omis pour un modèle choisi, qui peut les refuser (modèles à raisonnement)."""
    return {} if _current.get() is not None else {"temperature": temperature}


def openai_model(default: str) -> str:
    """Modèle OpenAI de la requête : celui de la sélection, sinon ``default``."""
    ov = _current.get()
    if ov is not None and ov.provider in OPENAI_FAMILY:
        return ov.model_or(default)
    return default


def tier() -> str:
    """Niveau d'intelligence de la requête ; FAST sans en-tête ou avec une valeur inconnue."""
    return _tier.get()


def set_tier(value: str):
    return _tier.set(value if value in TIERS else "FAST")


def allowed() -> bool:
    """Le serveur Atlas a permis un appel à un modèle pour cette requête."""
    return _allowed.get()


def set_allowed(value: bool):
    return _allowed.set(value)


def note_usage(model: str, resp) -> None:
    """Ajoute les jetons d'une réponse à la mesure de la requête."""
    holder = _usage.get()
    if holder is None:
        return
    usage = getattr(resp, "usage", None)
    holder["model"] = model
    for key, names in (("in", ("input_tokens", "prompt_tokens")), ("out", ("output_tokens", "completion_tokens"))):
        count = next((v for v in (getattr(usage, n, None) for n in names) if isinstance(v, int)), 0)
        holder[key] = holder.get(key, 0) + count


def note_call(engine: str, ok: bool, started: float) -> None:
    holder = _usage.get()
    if holder is None:
        return
    ov = _current.get()
    holder["provider"] = ov.provider if ov is not None else engine
    if ov is not None and ov.model:
        holder["model"] = ov.model
    holder["ms"] = holder.get("ms", 0) + round((time.perf_counter() - started) * 1000)
    holder["calls"] = holder.get("calls", 0) + 1
    holder["ok"] = ok


def set_current(value: Override | None):
    return _current.set(value)


def reset(token) -> None:
    _current.reset(token)


def failure_code(exc: BaseException) -> str | None:
    """Code d'un échec qui durera tant que l'agence n'agit pas (clé, modèle, crédit), sinon ``None``."""
    if isinstance(exc, LlmOverrideError):
        return exc.code if exc.code == "LLM_BASE_URL_REFUSED" else None
    status = getattr(exc, "status_code", None)
    code = getattr(exc, "code", None)
    text = str(exc).lower()
    if status == 402 or code == "insufficient_quota" or (
        status in (400, 429) and ("credit balance" in text or "insufficient_quota" in text)
    ):
        return "LLM_CREDIT_EXHAUSTED"
    if status in (401, 403):
        return "LLM_KEY_REFUSED"
    if status == 404 or code == "model_not_found" or (
        status == 400 and "model" in text and ("not exist" in text or "not found" in text)
    ):
        return "LLM_MODEL_REFUSED"
    # Une photo illisible ou un texte trop long ne concernent que cette demande : pas d'alerte.
    one_off = "image" in text and ("format" in text or "type" in text)
    if status in (400, 422) and not one_off and (
        code in ("unsupported_parameter", "unsupported_value") or "not support" in text
    ):
        return "LLM_MODEL_UNSUITABLE"
    return None


def note_failure(exc: BaseException) -> str:
    """Retient l'échec durable de la sélection et renvoie un texte sans la clé, bon à journaliser."""
    text = str(exc)
    ov = _current.get()
    if ov is None:
        return text
    holder, code = _failure.get(), failure_code(exc)
    if holder is not None and code:
        holder["code"] = code
    if code:
        # Le texte du fournisseur peut recopier une partie de la clé : le code suffit.
        return code
    return text.replace(ov.api_key, REDACTED) if ov.api_key else text


def _is_private_address(address: str) -> bool:
    ip = ipaddress.ip_address(address)
    ip = getattr(ip, "ipv4_mapped", None) or ip
    return not ip.is_global or ip.is_multicast or ip.is_reserved


def validate_base_url(url: str) -> str:
    """Adresse d'un fournisseur compatible OpenAI : https, hôte public uniquement.

    Refuse ``localhost``, les adresses privées, de boucle, de lien local, et tout nom qui se
    résout vers l'un d'eux. Lève :class:`LlmOverrideError` (``LLM_BASE_URL_REFUSED``).
    """
    refused = LlmOverrideError("LLM_BASE_URL_REFUSED", "Adresse du fournisseur refusée : https public seulement.")
    try:
        parsed = urlparse(url or "")
    except ValueError as exc:
        raise refused from exc
    if parsed.scheme != "https" or not parsed.hostname or parsed.username or parsed.password:
        raise refused
    host = parsed.hostname
    if host.lower() in {"localhost"} or host.lower().endswith((".local", ".internal")):
        raise refused
    try:
        if _is_private_address(host):
            raise refused
        addresses = [host]
    except ValueError:
        try:
            infos = socket.getaddrinfo(host, parsed.port or 443, proto=socket.IPPROTO_TCP)
        except socket.gaierror as exc:
            raise LlmOverrideError("LLM_HOST_UNKNOWN", "Adresse du fournisseur introuvable.") from exc
        addresses = [info[4][0] for info in infos]
    for address in addresses:
        try:
            if _is_private_address(address):
                raise refused
        except ValueError:
            continue
    return url


def from_headers(headers: dict[str, str]) -> Override | None:
    """Lit les en-têtes ``X-LLM-*``. Sans ``X-LLM-Provider``, pas de sélection."""
    provider = (headers.get("x-llm-provider") or "").strip().lower()
    if not provider:
        return None
    if provider not in PROVIDERS:
        raise LlmOverrideError("LLM_PROVIDER_UNKNOWN", "Fournisseur d'IA inconnu.")
    model = (headers.get("x-llm-model") or "").strip() or None
    base_url = (headers.get("x-llm-base-url") or "").strip() or None
    api_key = (headers.get("x-llm-api-key") or "").strip()
    if provider == "openai_compatible":
        if not base_url:
            raise LlmOverrideError("LLM_BASE_URL_REFUSED", "Adresse du fournisseur manquante.")
        validate_base_url(base_url)
    return Override(provider=provider, model=model, base_url=base_url, api_key=api_key)


def _trusted(api_key: bytes) -> bool:
    from config import settings  # noqa: PLC0415

    return secrets.compare_digest(api_key, settings.api_key.encode("utf-8"))


class LlmOverrideMiddleware:
    """Middleware ASGI : pose la sélection de la requête, puis la retire à la fin.

    Lue seulement avec la clé d'API du brain, qui est joignable depuis Internet. Une sélection
    invalide n'est pas ignorée : 400 avec son code pour un contrôle (``/api/llm/check``) ou un
    fournisseur inconnu ; ailleurs l'adresse avait été acceptée, c'est donc une panne (503).
    """

    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        if scope.get("type") != "http":
            await self.app(scope, receive, send)
            return
        raw = [(k.lower(), v) for k, v in scope.get("headers", [])]
        headers = {k.decode("latin-1"): v.decode("latin-1") for k, v in raw if k.startswith(b"x-llm-")}
        if headers and not _trusted(dict(raw).get(b"x-api-key", b"")):
            headers = {}
        try:
            # Hors de la boucle : le contrôle de l'adresse interroge le DNS.
            override = await asyncio.to_thread(from_headers, headers) if headers else None
        except LlmOverrideError as exc:
            body = ('{"code":"%s","message":"%s"}' % (exc.code, exc.message)).encode("utf-8")
            outage = exc.code != "LLM_PROVIDER_UNKNOWN" and scope.get("path") != "/api/llm/check"
            answer = [(b"content-type", b"application/json"), (b"content-length", str(len(body)).encode())]
            if outage and failure_code(exc):
                answer.append((FAILURE_HEADER, exc.code.encode()))
            await send({"type": "http.response.start", "status": 503 if outage else 400, "headers": answer})
            await send({"type": "http.response.body", "body": body})
            return
        token = set_current(override)
        failure: dict = {}
        failure_token = _failure.set(failure)
        usage: dict = {}
        usage_token = _usage.set(usage)
        allowed_token = _allowed.set(headers.get("x-llm-allowed") == "1")
        tier_token = set_tier((headers.get("x-llm-tier") or "").strip().upper())

        async def send_with_failure(message):
            if message["type"] == "http.response.start" and (failure.get("code") or usage):
                extra = [(FAILURE_HEADER, failure["code"].encode())] if failure.get("code") else []
                if usage:
                    extra.append((USAGE_HEADER, json.dumps(usage).encode("ascii")))
                message = {**message, "headers": [*message.get("headers", []), *extra]}
            await send(message)

        try:
            await self.app(scope, receive, send_with_failure)
        finally:
            _tier.reset(tier_token)
            _allowed.reset(allowed_token)
            _usage.reset(usage_token)
            _failure.reset(failure_token)
            reset(token)
