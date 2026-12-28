"""Mistral, adresse européenne : traitement dans l'UE ou l'AELE (toujours hors du Maroc, loi 09-08).

Même protocole qu'OpenAI, avec ses règles : `max_tokens`, champs facultatifs en `anyOf`, photos
dans la requête, pas de PDF. Seulement par le choix d'une agence ou de la plateforme, jamais par une
clé du serveur. L'adresse est fixe : aucune bascule vers une autre région.
"""

from config import settings
from llm import override

ENGINE = "mistral"


def client(timeout: float, max_retries: int = 1):
    from openai import AsyncOpenAI  # noqa: PLC0415 (moteur optionnel)

    ov = override.current()
    if ov is None or ov.provider != ENGINE:
        raise RuntimeError("Mistral n'est utilisé que sur le choix d'une agence ou de la plateforme")
    return AsyncOpenAI(
        api_key=ov.api_key, base_url=settings.mistral_base_url, timeout=timeout, max_retries=max_retries
    )
