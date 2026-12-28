"""Seule porte de sortie du brain vers un modèle de langage (SF-27, A5).

Deux entrées : :func:`json_answer` (réponse contrainte par un schéma) et :func:`chat` (conversation,
avec outils). Elles choisissent le moteur, le délai et le repli, et mesurent chaque appel.

Règles :
- sans l'accord du serveur Atlas pour cette requête (``X-LLM-Allowed``), aucun moteur n'est appelé,
  clés du serveur comprises ;
- un fournisseur choisi (agence ou plateforme) est utilisé seul, sans repli ;
- le moteur Cerebras du serveur ne sert qu'au développement (R-IA-11).
"""

from __future__ import annotations

import json
import logging
import time
from collections.abc import Callable
from dataclasses import dataclass
from typing import Any

import httpx

from config import settings
from llm import cerebras, claude, mistral, override

logger = logging.getLogger("brain.llm")

OLLAMA = "ollama"
# Textes et photos, puis conversation (Ollama n'a pas les outils de l'assistant).
JSON_ORDER = ("openai", claude.ENGINE, cerebras.ENGINE, OLLAMA)
CHAT_ORDER = (claude.ENGINE, "openai", cerebras.ENGINE)


class LlmUnavailable(Exception):
    """Aucun moteur permis, ou aucun n'a donné de réponse utilisable."""


class UnsupportedInput(Exception):
    """Le moteur choisi ne sait pas lire cette entrée (photo par adresse, PDF…)."""


@dataclass(frozen=True)
class Image:
    url: str | None
    b64: str | None
    content_type: str


@dataclass(frozen=True)
class ChatAnswer:
    text: str | None
    tool_calls: list[dict]  # {"id", "name", "input"}


def _server_engines() -> set[str]:
    ready = set()
    if settings.openai_enabled and settings.openai_api_key:
        ready.add("openai")
    if claude.enabled():
        ready.add(claude.ENGINE)
    if cerebras.enabled() and settings.brain_env == "development":
        ready.add(cerebras.ENGINE)
    if settings.ollama_enabled:
        ready.add(OLLAMA)
    return ready


def engines(order: tuple[str, ...] = JSON_ORDER) -> list[str]:
    """Les moteurs utilisables pour cette requête, dans l'ordre d'essai."""
    if not override.allowed():
        return []
    forced = override.engine_override()
    if forced is not None:
        return [forced]
    ready = _server_engines()
    return [e for e in order if e in ready]


# ---------------------------------------------------------------- Réponse JSON


def _openai_format(name: str, schema: dict) -> dict:
    return {"type": "json_schema", "json_schema": {"name": name, "strict": True, "schema": schema}}


def _messages(system: str | None, content: Any) -> list[dict]:
    head = [{"role": "system", "content": system}] if system else []
    return [*head, {"role": "user", "content": content}]


def _data_uri(image: Image) -> str:
    return f"data:{image.content_type};base64,{image.b64}"


async def _json_openai(ask: "_Ask") -> dict:
    content: Any = ask.prompt
    if ask.image:
        url = ask.image.url or _data_uri(ask.image)
        content = [
            {"type": "text", "text": ask.prompt},
            {"type": "image_url", "image_url": {"url": url, "detail": "high"}},
        ]
    model = override.openai_model(ask.models.get("openai") or settings.openai_model)
    resp = await override.openai_client(timeout=ask.timeout).chat.completions.create(
        model=model,
        **override.openai_options(ask.temperature),
        messages=_messages(ask.system, content),
        response_format=_openai_format(ask.name, ask.schema),
    )
    override.note_usage(model, resp)
    return json.loads(resp.choices[0].message.content or "")


async def _json_claude(ask: "_Ask") -> dict:
    content: Any = ask.prompt
    if ask.image:
        content = [
            claude.image_block(ask.image.url, ask.image.b64, ask.image.content_type),
            {"type": "text", "text": ask.prompt},
        ]
    server_model = ask.models.get(claude.ENGINE) if override.current() is None else None
    return await claude.json_completion(
        content, ask.schema, system=ask.system, model=server_model, max_tokens=ask.max_tokens, timeout=ask.timeout
    )


async def _json_cerebras(ask: "_Ask") -> dict:
    content: Any = ask.prompt
    if ask.image:
        content = [
            {"type": "text", "text": ask.prompt},
            cerebras.image_part(ask.image.url, ask.image.b64, ask.image.content_type),
        ]
    return await cerebras.json_completion(
        content, ask.schema, ask.name, system=ask.system, model=ask.models.get(cerebras.ENGINE), timeout=ask.timeout
    )


async def _json_mistral(ask: "_Ask") -> dict:
    content: Any = ask.prompt
    if ask.image:
        if not ask.image.b64:
            raise UnsupportedInput("Mistral a besoin de l'image elle-même : importez la photo dans Atlas.")
        content = [
            {"type": "text", "text": ask.prompt},
            {"type": "image_url", "image_url": {"url": _data_uri(ask.image)}},
        ]
    model = override.current().model_or("")
    resp = await mistral.client(ask.timeout).chat.completions.create(
        model=model,
        messages=_messages(ask.system, content),
        max_tokens=ask.max_tokens,
        response_format=_openai_format(ask.name, cerebras.to_cerebras_schema(ask.schema)),
    )
    override.note_usage(model, resp)
    return json.loads(resp.choices[0].message.content or "")


async def _json_ollama(ask: "_Ask") -> dict:
    if ask.image and not ask.image.b64:
        # Le brain ne télécharge pas d'adresse lui-même (pas de requête vers des adresses arbitraires).
        raise UnsupportedInput("Ollama a besoin de l'image elle-même : importez la photo dans Atlas.")
    messages = _messages(ask.system, ask.prompt)
    if ask.image:
        messages[-1]["images"] = [ask.image.b64]
    model = ask.models.get(OLLAMA) or settings.ollama_model
    async with httpx.AsyncClient(timeout=ask.timeout) as http:
        r = await http.post(
            f"{settings.ollama_url}/api/chat",
            json={
                "model": model,
                "stream": False,
                "format": ask.schema,
                "options": {"temperature": ask.temperature},
                "messages": messages,
            },
        )
        r.raise_for_status()
        override.note_usage(model, None)
        return json.loads(r.json()["message"]["content"])


JSON_ENGINES: dict[str, Callable] = {
    "openai": _json_openai,
    claude.ENGINE: _json_claude,
    cerebras.ENGINE: _json_cerebras,
    mistral.ENGINE: _json_mistral,
    OLLAMA: _json_ollama,
}


@dataclass(frozen=True)
class _Ask:
    prompt: str
    schema: dict
    name: str
    system: str | None
    image: Image | None
    temperature: float
    timeout: float
    max_tokens: int
    models: dict[str, str]


async def json_answer(
    prompt: str,
    schema: dict,
    name: str,
    *,
    parse: Callable[[dict], Any] = lambda data: data,
    system: str | None = None,
    image: Image | None = None,
    temperature: float = 0.0,
    timeout: float | None = None,
    max_tokens: int = 4096,
    models: dict[str, str] | None = None,
) -> tuple[Any, str]:
    """Renvoie (``parse(réponse)``, moteur). Une réponse que ``parse`` refuse compte comme un échec.

    ``models`` : modèle du serveur par moteur, sans effet quand un fournisseur est choisi.
    """
    ask = _Ask(prompt, schema, name, system, image, temperature, timeout or settings.vision_timeout_seconds,
               max_tokens, models or {})
    last = "aucun moteur"
    for engine in engines():
        started = time.perf_counter()
        ok = False
        try:
            answer = parse(await JSON_ENGINES[engine](ask))
            ok = True
            return answer, engine
        except UnsupportedInput:
            raise
        except Exception as exc:  # noqa: BLE001 (réseau, quota, réponse illisible : moteur suivant)
            last = override.note_failure(exc)
            logger.warning("%s : %s a échoué : %s", name, engine, last)
        finally:
            override.note_call(engine, ok, started)
    raise LlmUnavailable(last)


# ---------------------------------------------------------------- Conversation


async def _chat_claude(ask: "_Chat") -> ChatAnswer:
    model = claude.model_name()
    extra = {"tools": [{"name": t["name"], "description": t["description"], "input_schema": t["input_schema"]}
                       for t in ask.tools]} if ask.tools else {}
    resp = await claude._client(ask.timeout).messages.create(
        model=model,
        max_tokens=ask.max_tokens,
        system=ask.system,
        messages=ask.to_claude(),
        **extra,
    )
    override.note_usage(model, resp)
    if resp.stop_reason == "refusal":
        raise claude.ClaudeError("refus du modèle")
    return ChatAnswer(
        "".join(b.text for b in resp.content if b.type == "text"),
        [{"id": b.id, "name": b.name, "input": b.input or {}} for b in resp.content if b.type == "tool_use"],
    )


async def _chat_openai_like(ask: "_Chat", engine: str) -> ChatAnswer:
    limit = "max_completion_tokens"
    if engine == cerebras.ENGINE:
        client, model = cerebras._client(ask.timeout, ask.retries), cerebras.model_name()
    elif engine == mistral.ENGINE:
        client, model, limit = mistral.client(ask.timeout, ask.retries), override.current().model_or(""), "max_tokens"
    else:
        client = override.openai_client(timeout=ask.timeout, max_retries=ask.retries)
        model = override.openai_model(settings.openai_model)
    extra = {"tools": [{"type": "function", "function": {
        "name": t["name"], "description": t["description"], "parameters": t["input_schema"]}}
        for t in ask.tools]} if ask.tools else {}
    resp = await client.chat.completions.create(
        model=model, messages=ask.to_openai(), **{limit: ask.max_tokens}, **extra
    )
    override.note_usage(model, resp)
    msg = resp.choices[0].message
    calls = [{"id": c.id, "name": c.function.name, "input": json.loads(c.function.arguments or "{}")}
             for c in (getattr(msg, "tool_calls", None) or [])]
    return ChatAnswer(msg.content or "", calls)


@dataclass(frozen=True)
class _Chat:
    system: str
    to_claude: Callable[[], list[dict]]
    to_openai: Callable[[], list[dict]]
    tools: list[dict]
    max_tokens: int
    timeout: float
    retries: int


async def chat(
    system: str,
    to_claude: Callable[[], list[dict]],
    to_openai: Callable[[], list[dict]],
    *,
    tools: list[dict] | None = None,
    max_tokens: int,
    timeout: float,
    retries: int = 1,
) -> tuple[ChatAnswer, str]:
    """Un tour de conversation avec le premier moteur permis, sans repli : une conversation ne change
    pas de modèle en route. ``to_claude`` et ``to_openai`` écrivent les messages au format du moteur."""
    ready = engines(CHAT_ORDER)
    if not ready:
        raise LlmUnavailable("aucun moteur")
    engine, ask = ready[0], _Chat(system, to_claude, to_openai, tools or [], max_tokens, timeout, retries)
    started, ok = time.perf_counter(), False
    try:
        answer = await (_chat_claude(ask) if engine == claude.ENGINE else _chat_openai_like(ask, engine))
        ok = True
        return answer, engine
    except UnsupportedInput:
        raise
    except Exception as exc:  # noqa: BLE001 (panne, quota, réponse illisible : jamais de réponse inventée)
        reason = override.note_failure(exc)
        logger.warning("Conversation (%s) indisponible : %s", engine, reason)
        raise LlmUnavailable(reason) from exc
    finally:
        override.note_call(engine, ok, started)
