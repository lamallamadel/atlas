"""Appels aux modèles de vision et de texte (OpenAI, Claude, Cerebras ou Ollama).

Ordre : OpenAI s'il est activé, puis Claude, puis Cerebras, puis Ollama. Aucun repli « inventé » : si aucun
moteur n'est disponible, l'appelant reçoit VisionUnavailable.
"""

import json


from llm import gateway
from config import settings
from vision.schemas import ANALYSIS_PROMPT, PHOTO_ANALYSIS_JSON_SCHEMA, PhotoAnalysis

class VisionUnavailable(Exception):
    """Aucun moteur de vision n'est activé ou joignable."""


# Le moteur actif ne sait pas traiter cette entrée (ex. URL avec Ollama).
VisionUnsupportedInput = gateway.UnsupportedInput


def engines_enabled() -> list[str]:
    return gateway.engines()


def _context_text(context: dict | None) -> str:
    if not context:
        return ""
    parts = [f"{k} : {v}" for k, v in context.items() if v not in (None, "")]
    return "\n\nContexte déclaré par l'agent (à ne pas recopier si non visible) :\n" + "\n".join(parts)


async def analyze_photo(
    image_url: str | None, image_b64: str | None, content_type: str, context: dict | None
) -> tuple[PhotoAnalysis, str]:
    """Analyse une photo. Renvoie (analyse, moteur utilisé)."""
    if not engines_enabled():
        raise VisionUnavailable("Aucun moteur de vision permis pour cette demande.")
    try:
        return await gateway.json_answer(
            ANALYSIS_PROMPT + _context_text(context),
            PHOTO_ANALYSIS_JSON_SCHEMA,
            "photo_analysis",
            parse=PhotoAnalysis.model_validate,
            image=gateway.Image(image_url, image_b64, content_type),
            models={
                "openai": settings.openai_vision_model,
                "anthropic": settings.anthropic_vision_model,
                "cerebras": settings.cerebras_vision_model,
                "ollama": settings.ollama_vision_model,
            },
        )
    except gateway.LlmUnavailable as exc:
        raise VisionUnavailable(f"Tous les moteurs de vision ont échoué : {exc}") from exc


DESCRIPTION_SCHEMA = {
    "type": "object",
    "additionalProperties": False,
    "required": ["description"],
    "properties": {"description": {"type": "string"}},
}

LANG_NAMES = {"fr": "français", "ar": "arabe", "en": "anglais"}


# Noms donnés au modèle : un nom technique en anglais finit dans le texte (« le district »).
FACT_NAMES = {
    "title": "titre",
    "category": "bien",
    "type": "offre",
    "city": "ville",
    "district": "quartier",
    "surface": "surface_m2",
    "rooms": "pieces",
    "bedrooms": "chambres",
    "bathrooms": "salles_de_bain",
    "floor": "etage",
    "total_floors": "etages_de_l_immeuble",
    "year_built": "annee_de_construction",
    "land_surface": "surface_du_terrain_m2",
    "furnished": "meuble",
    "features": "equipements",
}
# Affiché à côté du texte et modifié sans lui : une description qui le cite devient fausse.
FACTS_LEFT_OUT = {"price", "currency"}


def _named_facts(facts: dict) -> dict:
    """Faits non vides, sous leur nom français ; la fiche passe avant ce que montrent les photos."""
    out: dict = {}
    for key, value in facts.items():
        if key in FACTS_LEFT_OUT or value is None or value in ("", []):
            continue
        if isinstance(value, float) and value.is_integer():
            value = int(value)
        out.setdefault(FACT_NAMES.get(key, key), value)
    return out


def _length(facts: dict, short: bool) -> str:
    """Longueur selon ce qu'il y a à dire : trop grande, elle fait broder le modèle.

    En phrases, jamais en mots : un modèle qui réfléchit compte les mots un par un et y épuise sa réponse.
    """
    if short:
        return "2 phrases courtes"
    said = sum(len(v) if isinstance(v, list) else 1 for k, v in facts.items() if k != "titre")
    if said <= 10:
        return "2 ou 3 phrases"
    return "4 ou 5 phrases" if said <= 20 else "6 à 8 phrases"


def description_prompt(facts: dict, lang: str, short: bool = False) -> str:
    named = _named_facts(facts)
    return (
        f"Rédige la description d'une annonce immobilière en {LANG_NAMES.get(lang, lang)}, "
        f"en {_length(named, short)}, comme un agent immobilier qui présente le bien à un acheteur ou à un "
        "locataire : ton professionnel et sobre, phrases naturelles et variées.\n"
        "Commence par le bien et sa situation, puis l'intérieur, puis les équipements. Regroupe les faits au lieu "
        "de faire une phrase pour chacun. Ne nomme pas les rubriques (pas de « le type de bien est ») et ne parle "
        "ni de l'annonce, ni de la fiche, ni des photos. Ne signale jamais ce qui manque : si les faits sont peu "
        "nombreux, écris un texte plus court.\n"
        "Utilise UNIQUEMENT les faits ci-dessous (déclarés par l'agent ou observés sur les photos). "
        "N'invente aucune caractéristique, aucun avantage, aucune distance, aucun chiffre absent. "
        "Pas d'emoji, pas de superlatifs, pas de formule publicitaire.\n\n"
        f"Faits :\n{json.dumps(named, ensure_ascii=False, indent=2)}"
    )


async def generate_description(facts: dict, lang: str, short: bool = False) -> tuple[str, str] | None:
    """Renvoie (texte, moteur) ou None si aucun moteur n'est disponible."""
    prompt = description_prompt(facts, lang, short)
    try:
        return await gateway.json_answer(
            prompt, DESCRIPTION_SCHEMA, "listing_description",
            parse=lambda data: data["description"].strip(), temperature=0.3,
        )
    except gateway.LlmUnavailable:
        return None
