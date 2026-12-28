"""Appels à Cerebras (API compatible OpenAI) partagés par les modules du brain.

Deux usages : le fournisseur choisi par une agence ou la plateforme (SF-29, clé et modèle lus dans
`llm_override`), ou le moteur du serveur (variables CEREBRAS_*), prévu pour le développement : compte Cerebras de développement, données fictives seulement. Coupé par
défaut (CEREBRAS_ENABLED=false). La clé est lue dans CEREBRAS_API_KEY, posée dans
l'environnement et jamais dans le dépôt.

Cerebras est une société américaine et ne publie pas où ses serveurs traitent les requêtes :
ne pas allumer le moteur du serveur avec des données réelles d'agences (loi 09-08, transfert hors du Maroc).

Modèles proposés au compte (21 déc. 2026) :
- `qwen-3.8-27b` : lit les images, sortie JSON stricte, quotas larges (450 requêtes/minute) ;
  modèle par défaut des textes et des photos.
- `gpt-oss-120b` : texte seulement, sortie JSON stricte, 5 requêtes/minute.
- `inkling-2-small` : lit les images, aperçu limité, 15 requêtes/minute.

Les images partent en base64 (Cerebras refuse les adresses https). Le client OpenAI réessaie
de lui-même, avec attente croissante, quand Cerebras répond 429 (quota de la minute).
"""

import copy
import json
import logging

from llm import override as llm_override
from config import settings

logger = logging.getLogger("cerebras-client")

ENGINE = "cerebras"


class CerebrasError(Exception):
    """Réponse inutilisable ou entrée refusée par Cerebras."""


def enabled() -> bool:
    return bool(settings.cerebras_enabled and settings.cerebras_api_key)


def image_part(image_url: str | None, image_b64: str | None, content_type: str) -> dict:
    """Bloc image au format OpenAI. Cerebras n'accepte que l'image elle-même (data URI)."""
    if not image_b64:
        raise CerebrasError("Cerebras ne lit pas les images par adresse : il faut l'image elle-même.")
    return {"type": "image_url", "image_url": {"url": f"data:{content_type};base64,{image_b64}"}}


def to_cerebras_schema(schema: dict) -> dict:
    """Réécrit `{"type": [t, "null"]}` en `anyOf` (forme documentée par Cerebras)."""

    def walk(node):
        if isinstance(node, list):
            return [walk(n) for n in node]
        if not isinstance(node, dict):
            return node
        node = {k: walk(v) for k, v in node.items()}
        t = node.get("type")
        if isinstance(t, list) and "null" in t and len(t) == 2:
            base = next(x for x in t if x != "null")
            rest = {k: v for k, v in node.items() if k != "type"}
            return {"anyOf": [{**rest, "type": base}, {"type": "null"}]}
        return node

    return walk(copy.deepcopy(schema))


def _selected() -> "llm_override.Override | None":
    """Le choix de la requête en cours, si c'est Cerebras."""
    ov = llm_override.current()
    return ov if ov is not None and ov.provider == ENGINE else None


def model_name(default: str | None = None) -> str:
    """Modèle choisi par l'agence ou la plateforme, sinon celui du serveur."""
    server = default or settings.cerebras_model
    ov = _selected()
    return ov.model_or(server) if ov else server


def _client(timeout: float, max_retries: int | None = None):
    from openai import AsyncOpenAI  # noqa: PLC0415 (import paresseux : moteur optionnel)

    ov = _selected()
    return AsyncOpenAI(
        api_key=ov.api_key if ov else settings.cerebras_api_key,
        base_url=settings.cerebras_base_url,
        timeout=timeout,
        max_retries=settings.cerebras_max_retries if max_retries is None else max_retries,
    )


async def json_completion(
    content: str | list[dict],
    schema: dict,
    name: str,
    *,
    system: str | None = None,
    model: str | None = None,
    max_tokens: int = 8192,
    timeout: float | None = None,
    max_retries: int | None = None,
) -> dict:
    """Envoie un message utilisateur et renvoie le JSON conforme à `schema`."""
    messages: list[dict] = []
    if system:
        messages.append({"role": "system", "content": system})
    messages.append({"role": "user", "content": content})
    extra: dict = {}
    if settings.cerebras_reasoning_effort and not _selected():
        # Passé hors signature : le SDK openai du brain (1.50) ne connaît pas encore ce paramètre.
        extra["extra_body"] = {"reasoning_effort": settings.cerebras_reasoning_effort}
    wait = timeout or settings.vision_timeout_seconds
    client = _client(wait) if max_retries is None else _client(wait, max_retries)
    resp = await client.chat.completions.create(
        model=model_name(model),
        messages=messages,
        max_completion_tokens=max_tokens,
        response_format={
            "type": "json_schema",
            "json_schema": {"name": name, "strict": True, "schema": to_cerebras_schema(schema)},
        },
        **extra,
    )
    llm_override.note_usage(model_name(model), resp)
    choice = resp.choices[0]
    if choice.finish_reason == "length":
        raise CerebrasError("réponse coupée (max_completion_tokens)")
    text = choice.message.content
    if not text:
        raise CerebrasError("réponse sans texte")
    return json.loads(text)
