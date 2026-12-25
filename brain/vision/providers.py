"""Appels aux modèles de vision et de texte (OpenAI, Claude, Cerebras ou Ollama).

Ordre : OpenAI s'il est activé, puis Claude, puis Cerebras, puis Ollama. Aucun repli « inventé » : si aucun
moteur n'est disponible, l'appelant reçoit VisionUnavailable.
"""

import json
import logging

import httpx

import cerebras_client
import claude_client
import llm_override
from config import settings
from vision.schemas import ANALYSIS_PROMPT, PHOTO_ANALYSIS_JSON_SCHEMA, PhotoAnalysis

logger = logging.getLogger("vision.providers")


class VisionUnavailable(Exception):
    """Aucun moteur de vision n'est activé ou joignable."""


class VisionUnsupportedInput(Exception):
    """Le moteur actif ne sait pas traiter cette entrée (ex. URL avec Ollama)."""


def engines_enabled() -> list[str]:
    forced = llm_override.engine_override()
    if forced is not None:
        return [forced]
    engines = []
    if settings.openai_enabled and settings.openai_api_key:
        engines.append("openai")
    if claude_client.enabled():
        engines.append(claude_client.ENGINE)
    if cerebras_client.enabled():
        engines.append(cerebras_client.ENGINE)
    if settings.ollama_enabled:
        engines.append("ollama")
    return engines


def _context_text(context: dict | None) -> str:
    if not context:
        return ""
    parts = [f"{k} : {v}" for k, v in context.items() if v not in (None, "")]
    return "\n\nContexte déclaré par l'agent (à ne pas recopier si non visible) :\n" + "\n".join(parts)


async def _analyze_openai(image_url: str | None, image_b64: str | None, content_type: str, context: dict | None) -> PhotoAnalysis:
    client = llm_override.openai_client(timeout=settings.vision_timeout_seconds)
    url = image_url or f"data:{content_type};base64,{image_b64}"
    resp = await client.chat.completions.create(
        model=llm_override.openai_model(settings.openai_vision_model or settings.openai_model),
        **llm_override.openai_options(0),
        messages=[
            {
                "role": "user",
                "content": [
                    {"type": "text", "text": ANALYSIS_PROMPT + _context_text(context)},
                    {"type": "image_url", "image_url": {"url": url, "detail": "high"}},
                ],
            }
        ],
        response_format={
            "type": "json_schema",
            "json_schema": {"name": "photo_analysis", "strict": True, "schema": PHOTO_ANALYSIS_JSON_SCHEMA},
        },
    )
    return PhotoAnalysis.model_validate_json(resp.choices[0].message.content)


async def _analyze_anthropic(image_url: str | None, image_b64: str | None, content_type: str, context: dict | None) -> PhotoAnalysis:
    data = await claude_client.json_completion(
        [
            claude_client.image_block(image_url, image_b64, content_type),
            {"type": "text", "text": ANALYSIS_PROMPT + _context_text(context)},
        ],
        PHOTO_ANALYSIS_JSON_SCHEMA,
        model=claude_client.model_name()
        if llm_override.current()
        else settings.anthropic_vision_model or settings.anthropic_model,
    )
    return PhotoAnalysis.model_validate(data)


async def _analyze_cerebras(image_url: str | None, image_b64: str | None, content_type: str, context: dict | None) -> PhotoAnalysis:
    data = await cerebras_client.json_completion(
        [
            {"type": "text", "text": ANALYSIS_PROMPT + _context_text(context)},
            cerebras_client.image_part(image_url, image_b64, content_type),
        ],
        PHOTO_ANALYSIS_JSON_SCHEMA,
        "photo_analysis",
        model=settings.cerebras_vision_model or settings.cerebras_model,
    )
    return PhotoAnalysis.model_validate(data)


async def _analyze_ollama(image_url: str | None, image_b64: str | None, context: dict | None) -> PhotoAnalysis:
    if image_b64 is None:
        # Le brain ne télécharge pas d'URL lui-même (pas de requête vers des adresses arbitraires).
        raise VisionUnsupportedInput("Ollama a besoin de l'image elle-même : importez la photo dans Atlas.")
    async with httpx.AsyncClient(timeout=settings.vision_timeout_seconds) as client:
        r = await client.post(
            f"{settings.ollama_url}/api/chat",
            json={
                "model": settings.ollama_vision_model,
                "stream": False,
                "format": PHOTO_ANALYSIS_JSON_SCHEMA,
                "options": {"temperature": 0},
                "messages": [
                    {"role": "user", "content": ANALYSIS_PROMPT + _context_text(context), "images": [image_b64]}
                ],
            },
        )
        r.raise_for_status()
        return PhotoAnalysis.model_validate_json(r.json()["message"]["content"])


async def analyze_photo(
    image_url: str | None, image_b64: str | None, content_type: str, context: dict | None
) -> tuple[PhotoAnalysis, str]:
    """Analyse une photo. Renvoie (analyse, moteur utilisé)."""
    engines = engines_enabled()
    if not engines:
        raise VisionUnavailable("Aucun moteur de vision activé (OPENAI_ENABLED, ANTHROPIC_ENABLED, CEREBRAS_ENABLED ou OLLAMA_ENABLED).")

    last_error: str | None = None
    for engine in engines:
        try:
            if engine == "openai":
                return await _analyze_openai(image_url, image_b64, content_type, context), engine
            if engine == claude_client.ENGINE:
                return await _analyze_anthropic(image_url, image_b64, content_type, context), engine
            if engine == cerebras_client.ENGINE:
                return await _analyze_cerebras(image_url, image_b64, content_type, context), engine
            return await _analyze_ollama(image_url, image_b64, context), engine
        except VisionUnsupportedInput:
            raise
        except Exception as e:  # on tente le moteur suivant
            logger.warning("Analyse %s échouée : %s", engine, last_error := llm_override.note_failure(e))
    raise VisionUnavailable(f"Tous les moteurs de vision ont échoué : {last_error}")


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
    for engine in engines_enabled():
        try:
            if engine == "openai":
                client = llm_override.openai_client(timeout=settings.vision_timeout_seconds)
                resp = await client.chat.completions.create(
                    model=llm_override.openai_model(settings.openai_model),
                    **llm_override.openai_options(0.3),
                    messages=[{"role": "user", "content": prompt}],
                    response_format={
                        "type": "json_schema",
                        "json_schema": {"name": "listing_description", "strict": True, "schema": DESCRIPTION_SCHEMA},
                    },
                )
                return json.loads(resp.choices[0].message.content)["description"].strip(), engine
            if engine == claude_client.ENGINE:
                data = await claude_client.json_completion(prompt, DESCRIPTION_SCHEMA)
                return data["description"].strip(), engine
            if engine == cerebras_client.ENGINE:
                data = await cerebras_client.json_completion(prompt, DESCRIPTION_SCHEMA, "listing_description")
                return data["description"].strip(), engine
            async with httpx.AsyncClient(timeout=settings.vision_timeout_seconds) as client:
                r = await client.post(
                    f"{settings.ollama_url}/api/chat",
                    json={
                        "model": settings.ollama_model,
                        "stream": False,
                        "format": DESCRIPTION_SCHEMA,
                        "messages": [{"role": "user", "content": prompt}],
                    },
                )
                r.raise_for_status()
                return json.loads(r.json()["message"]["content"])["description"].strip(), engine
        except Exception as e:
            logger.warning("Génération de description %s échouée : %s", engine, llm_override.note_failure(e))
    return None
