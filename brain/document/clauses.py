"""Clauses particulières d'un compromis, rédigées par un LLM à partir des points convenus.

Le modèle met en forme ; il n'invente rien. Ce qui est flou reste « [à préciser] ». Le serveur
Atlas vérifie ensuite que chaque nombre de la réponse figure dans les points donnés.
"""

import json
import logging

import httpx
from pydantic import BaseModel, Field

import cerebras_client
import claude_client
import llm_override
from config import settings

logger = logging.getLogger("document-service")

SYSTEM = (
    "Tu rédiges les « conditions particulières » d'un compromis de vente immobilière au Maroc, "
    "en français juridique sobre, à partir des points convenus entre les parties que l'agent te "
    "donne. Règles strictes : une clause par point convenu, dans le même ordre ; n'ajoute aucun "
    "fait, montant, date, délai, nom, banque, pourcentage ni condition qui ne figure pas dans les "
    "points ; ne cite aucun article de loi ; si un point est ambigu ou incomplet, écris "
    "« [à préciser] » à l'endroit du manque ; n'écris ni titre ni numérotation ; pas de formule de "
    "politesse. Réponds uniquement avec le JSON demandé."
)

SCHEMA = {
    "type": "object",
    "properties": {"clauses": {"type": "array", "items": {"type": "string"}}},
    "required": ["clauses"],
    "additionalProperties": False,
}


class ClausesRequest(BaseModel):
    points: str = Field(min_length=1, max_length=4000)
    # Rappel du contexte (ville, type de bien) : aide au vocabulaire, jamais une source de faits.
    context: str | None = Field(default=None, max_length=500)


class ClausesResponse(BaseModel):
    clauses: list[str]
    engine: str


class LlmUnavailable(Exception):
    pass


def engine() -> str | None:
    forced = llm_override.engine_override()
    if forced is not None:
        return forced
    if settings.openai_enabled and settings.openai_api_key:
        return "openai"
    if claude_client.enabled():
        return claude_client.ENGINE
    if cerebras_client.enabled():
        return cerebras_client.ENGINE
    if settings.ollama_enabled:
        return "ollama"
    return None


def _user(req: ClausesRequest) -> str:
    ctx = f"\nContexte (vocabulaire seulement) : {req.context}" if req.context else ""
    return f"Points convenus :\n{req.points}{ctx}\n\nRéponds avec {{\"clauses\": [\"…\", …]}}."


def _clean(raw: object) -> list[str]:
    if not isinstance(raw, dict) or not isinstance(raw.get("clauses"), list):
        raise ValueError("Réponse sans liste de clauses")
    out = [str(c).strip() for c in raw["clauses"] if str(c).strip()]
    if not out:
        raise ValueError("Aucune clause")
    return [c[:1500] for c in out[:20]]


async def _openai(req: ClausesRequest) -> list[str]:
    client = llm_override.openai_client()
    r = await client.chat.completions.create(
        model=llm_override.openai_model(settings.openai_model),
        **llm_override.openai_options(0.1),
        messages=[{"role": "system", "content": SYSTEM}, {"role": "user", "content": _user(req)}],
        response_format={"type": "json_schema", "json_schema": {"name": "clauses", "strict": True, "schema": SCHEMA}},
    )
    return _clean(json.loads(r.choices[0].message.content or "{}"))


async def _anthropic(req: ClausesRequest) -> list[str]:
    data = await claude_client.json_completion(_user(req), SCHEMA, system=SYSTEM, max_tokens=8000, timeout=60.0)
    return _clean(data)


async def _cerebras(req: ClausesRequest) -> list[str]:
    data = await cerebras_client.json_completion(
        _user(req), SCHEMA, "clauses", system=SYSTEM,
        model=settings.cerebras_clauses_model or settings.cerebras_model, timeout=60.0,
    )
    return _clean(data)


async def _ollama(req: ClausesRequest) -> list[str]:
    async with httpx.AsyncClient(timeout=60.0) as http:
        r = await http.post(
            f"{settings.ollama_url}/api/generate",
            json={
                "model": settings.ollama_model,
                "system": SYSTEM,
                "prompt": _user(req),
                "stream": False,
                "format": SCHEMA,
                "options": {"temperature": 0.1},
            },
        )
        r.raise_for_status()
        return _clean(json.loads(r.json()["response"]))


async def draft(req: ClausesRequest) -> ClausesResponse:
    e = engine()
    if e is None:
        raise LlmUnavailable()
    try:
        runner = {"openai": _openai, claude_client.ENGINE: _anthropic, cerebras_client.ENGINE: _cerebras}.get(e, _ollama)
        clauses = await runner(req)
    except Exception as exc:  # réseau, quota, JSON invalide
        llm_override.note_failure(exc)
        logger.warning("Clauses non rédigées (%s) : %s", e, type(exc).__name__)
        raise LlmUnavailable() from exc
    return ClausesResponse(clauses=clauses, engine=e)
