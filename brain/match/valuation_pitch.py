"""Argumentaire d'une estimation (SF-33, EX-AGT-087).

Le modèle rédige un texte à partir du calcul ; il ne calcule rien et ne reçoit que le calcul :
le bien confirmé par l'agent, la fourchette, le prix au m², le nombre de comparables, la zone,
la fiabilité et les corrections. Aucune annonce comparable ne lui est envoyée, ni aucun nom.

Le serveur d'Atlas relit le texte rendu : un montant absent du calcul ou le nom d'un autre
annonceur l'écarte au profit du texte sans IA. Ce service n'a pas de texte de repli : sans moteur
d'IA, il ne rend aucun texte.
"""

from __future__ import annotations

import json
import logging
from typing import Literal

from pydantic import BaseModel, Field

from llm import gateway

logger = logging.getLogger("match-service")

MAX_CHARS = 900


class Correction(BaseModel):
    nom: str = Field(max_length=40)
    pourcentage: float
    detail: str | None = Field(default=None, max_length=200)


class ValuationPitchRequest(BaseModel):
    type_bien: str | None = Field(default=None, max_length=60)
    transaction: Literal["vente", "location"] = "vente"
    ville: str = Field(max_length=120)
    quartier: str | None = Field(default=None, max_length=120)
    zone: Literal["quartier", "ville"] = "quartier"
    surface: float = Field(gt=0)
    etage: str | None = Field(default=None, max_length=60)
    etat: str | None = Field(default=None, max_length=60)
    fourchette_basse: int = Field(ge=0)
    mediane: int = Field(ge=0)
    fourchette_haute: int = Field(ge=0)
    prix_m2: int = Field(ge=0)
    devise: str = Field(default="MAD", max_length=3)
    comparables: int = Field(ge=3)
    fiabilite: Literal["bonne", "moyenne", "faible"]
    corrections: list[Correction] = Field(default=[], max_length=10)


class ValuationPitchResponse(BaseModel):
    texte: str | None = None
    moteur: str | None = None


PITCH_SCHEMA = {
    "type": "object",
    "additionalProperties": False,
    "properties": {"texte": {"type": "string"}},
    "required": ["texte"],
}


def valuation_pitch_prompt(req: ValuationPitchRequest) -> str:
    facts = req.model_dump(exclude_none=True)
    facts = {k: v for k, v in facts.items() if v not in ([], "")}
    unite = "par mois" if req.transaction == "location" else ""
    return (
        "Rédige en français l'argumentaire d'un avis de valeur immobilier, pour un agent qui le remet au "
        f"propriétaire d'un bien. Un seul paragraphe de {MAX_CHARS} caractères au plus, ton posé et factuel, "
        "sans markdown, sans emoji, sans formule de politesse.\n"
        "Explique où le bien se situe dans la fourchette et ce que les corrections changent.\n"
        "Tu ne calcules rien. Chaque montant, chaque pourcentage, chaque surface et chaque nombre du texte "
        "doit être repris tel quel du calcul ci-dessous : n'en arrondis aucun, n'en déduis aucun autre "
        "(ni écart, ni total, ni année, ni délai de vente).\n"
        "Ne cite aucune agence, aucun annonceur, aucune annonce, aucun site, aucun lien, aucun numéro de "
        "téléphone. N'annonce ni prix de vente, ni garantie : le calcul repose sur des prix affichés.\n"
        + (f"Les montants sont des loyers {unite}.\n" if unite else "")
        + f"\nCalcul :\n{json.dumps(facts, ensure_ascii=False, indent=2)}"
    )


def _texte(data: dict) -> str:
    if not isinstance(data.get("texte"), str) or not data["texte"].strip():
        raise ValueError("réponse sans texte")
    return " ".join(data["texte"].split())


async def _call_llm(prompt: str) -> tuple[str, str] | None:
    try:
        return await gateway.json_answer(prompt, PITCH_SCHEMA, "valuation_pitch", parse=_texte, temperature=0.3)
    except gateway.LlmUnavailable:
        return None


async def write_valuation_pitch(req: ValuationPitchRequest) -> ValuationPitchResponse:
    result = await _call_llm(valuation_pitch_prompt(req))
    if result is None:
        return ValuationPitchResponse()
    texte, engine = result
    return ValuationPitchResponse(texte=texte, moteur=engine)
