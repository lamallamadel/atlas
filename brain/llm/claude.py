"""Appels à Claude (Anthropic) partagés par les modules du brain.

Coupé par défaut (ANTHROPIC_ENABLED=false). La clé est lue dans ANTHROPIC_API_KEY, posée dans
l'environnement du serveur et jamais dans le dépôt.

Le traitement a lieu aux États-Unis : ne pas allumer ce moteur en production avant
l'autorisation CNDP du transfert (loi 09-08).

Chaque appel demande une sortie JSON contrainte par un schéma (`output_config.format`) ; la
réponse est donc du JSON valide, ou une erreur (refus, réponse coupée) que l'appelant traite
comme une panne du moteur.
"""

import json
import logging

from llm import override as llm_override
from config import settings

logger = logging.getLogger("claude-client")

ENGINE = "anthropic"


class ClaudeError(Exception):
    """Réponse inutilisable : refus, réponse coupée, pas de texte."""


def enabled() -> bool:
    ov = llm_override.current()
    if ov is not None:
        # Sélection de la requête : Claude seulement si c'est le fournisseur choisi (SF-29).
        return ov.provider == "anthropic" and bool(ov.api_key)
    return bool(settings.anthropic_enabled and settings.anthropic_api_key)


def model_name() -> str:
    """Modèle Claude de la requête.

    IA avancée demandée par le serveur Atlas (niveaux Premium et Réseau) : le modèle avancé, même
    quand la plateforme a choisi un modèle, car le serveur n'envoie jamais de niveau avec la clé
    d'une agence. Sinon celui de la sélection, sinon celui du serveur (IA rapide).
    """
    ov = llm_override.current()
    if llm_override.tier() != "FAST" and settings.anthropic_advanced_model and (
        ov is None or ov.provider == "anthropic"
    ):
        return settings.anthropic_advanced_model
    if ov is not None and ov.provider == "anthropic":
        return ov.model_or(settings.anthropic_model)
    return settings.anthropic_model


def effort() -> str:
    """Effort demandé à Claude : plus poussé pour l'IA avancée du niveau Réseau."""
    if llm_override.tier() == "ADVANCED_DEEP":
        return settings.anthropic_deep_effort
    return settings.anthropic_effort


def image_block(image_url: str | None, image_b64: str | None, content_type: str) -> dict:
    """Bloc image : l'image elle-même si on l'a, sinon son adresse https."""
    if image_b64:
        return {"type": "image", "source": {"type": "base64", "media_type": content_type, "data": image_b64}}
    return {"type": "image", "source": {"type": "url", "url": image_url}}


def _client(timeout: float):
    from anthropic import AsyncAnthropic  # noqa: PLC0415 (import paresseux : moteur optionnel)

    ov = llm_override.current()
    key = ov.api_key if ov is not None and ov.provider == "anthropic" else settings.anthropic_api_key
    return AsyncAnthropic(api_key=key, timeout=timeout, max_retries=1)


async def json_completion(
    content: str | list[dict],
    schema: dict,
    *,
    system: str | None = None,
    model: str | None = None,
    max_tokens: int = 4096,
    timeout: float | None = None,
) -> dict:
    """Envoie un message utilisateur et renvoie le JSON conforme à `schema`."""
    kwargs: dict = {}
    if system:
        kwargs["system"] = system
    client = _client(timeout or settings.vision_timeout_seconds)
    resp = await client.messages.create(
        model=model or model_name(),
        max_tokens=max_tokens,
        messages=[{"role": "user", "content": content}],
        output_config={
            # Modèle choisi par l'agence : tous n'acceptent pas « effort ».
            **({} if llm_override.current() else {"effort": effort()}),
            "format": {"type": "json_schema", "schema": schema},
        },
        **kwargs,
    )
    llm_override.note_usage(model or model_name(), resp)
    if resp.stop_reason == "refusal":
        raise ClaudeError("refus du modèle")
    if resp.stop_reason == "max_tokens":
        raise ClaudeError("réponse coupée (max_tokens)")
    text = next((b.text for b in resp.content if b.type == "text"), None)
    if not text:
        raise ClaudeError("réponse sans texte")
    return json.loads(text)
