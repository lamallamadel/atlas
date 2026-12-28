"""Clauses particulières d'un compromis, rédigées par un LLM à partir des points convenus.

Le modèle met en forme ; il n'invente rien. Ce qui est flou reste « [à préciser] ». Le serveur
Atlas vérifie ensuite que chaque nombre de la réponse figure dans les points donnés.
"""


from pydantic import BaseModel, Field

from llm import gateway
from config import settings

SYSTEM = (
    "Tu rédiges les « conditions particulières » d'un compromis de vente immobilière au Maroc, "
    "en français juridique sobre, à partir des points convenus entre les parties que l'agent te "
    "donne. Règles strictes : une clause par point convenu, dans le même ordre ; n'ajoute aucun "
    "fait, montant, date, délai, nom, banque, pourcentage ni condition qui ne figure pas dans les "
    "points ; ne cite aucun article de loi ; si un point est ambigu ou incomplet, écris "
    "« [à préciser] » à l'endroit du manque ; n'écris ni titre ni numérotation ; pas de formule de "
    "politesse ; un repère comme « [acheteur A] » ou « [vendeur A] » remplace un nom : recopie-le tel "
    "quel, crochets compris. Réponds uniquement avec le JSON demandé."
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


def engine() -> str | None:
    return next(iter(gateway.engines()), None)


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


async def draft(req: ClausesRequest) -> ClausesResponse:
    """Lève :class:`gateway.LlmUnavailable` : jamais de clause sans modèle."""
    clauses, engine_used = await gateway.json_answer(
        _user(req), SCHEMA, "clauses", parse=_clean, system=SYSTEM, temperature=0.1, timeout=60.0,
        max_tokens=8000, models={"cerebras": settings.cerebras_clauses_model},
    )
    return ClausesResponse(clauses=clauses, engine=engine_used)
