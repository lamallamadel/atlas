"""Suggestion au Tab d'Atlas IA : la suite probable de la question que l'agent tape.

Le modèle ne reçoit que le début de la question et la page ouverte (aucune donnée d'agence, aucun
outil) : il ne peut donc rien révéler. Réponse courte (une douzaine de mots au plus), vide quand
rien d'utile ne vient. Le serveur Atlas décide si l'agence veut cette suggestion par le modèle.
"""

from __future__ import annotations

import re

from pydantic import BaseModel, Field

import cerebras_client
import claude_client
import llm_override
from assistant.turn import LlmUnavailable, engine
from config import settings

TIMEOUT_SECONDS = 8
MAX_TOKENS = 40
MAX_WORDS = 14

SYSTEM = """Tu complètes la question qu'un agent immobilier tape dans l'assistant de son CRM (Atlas, au Maroc).
Donne seulement la suite du texte, sans répéter ce qui est déjà tapé, en français, 14 mots au plus.
Pas de nom de client, de prix, de date ou d'adresse que le texte ne contient pas déjà.
Si aucune suite utile ne vient, réponds par un texte vide."""


class CompleteRequest(BaseModel):
    text: str = Field(min_length=1, max_length=500)
    context: str = Field(default="", max_length=500)


class CompleteResponse(BaseModel):
    completion: str
    engine: str


def clean(text: str, completion: str) -> str:
    """Garde une suite courte, sur une ligne, sans le début répété ni guillemets."""
    c = (completion or "").strip().strip('"«»“”').replace("\n", " ")
    if c.lower().startswith(text.strip().lower()):
        c = c[len(text.strip()):]
    c = re.sub(r"\s+", " ", c)
    words = c.split(" ")
    if len(words) > MAX_WORDS:
        c = " ".join(words[:MAX_WORDS])
    if not c.strip():
        return ""
    # Une espace entre le texte et la suite si aucun des deux ne la porte.
    if not text.endswith((" ", "'", "’")) and not c.startswith((" ", ",", ".", "?", "!", "'", "’")):
        c = " " + c
    return c.rstrip()


async def run(req: CompleteRequest) -> CompleteResponse:
    name = engine()
    if name is None:
        raise LlmUnavailable("aucun moteur")
    user = f"Page ouverte : {req.context}\n\nTexte tapé : {req.text}" if req.context else f"Texte tapé : {req.text}"
    try:
        if name == "anthropic":
            client = claude_client._client(TIMEOUT_SECONDS)
            resp = await client.messages.create(
                model=claude_client.model_name(),
                max_tokens=MAX_TOKENS,
                system=SYSTEM,
                messages=[{"role": "user", "content": user}],
            )
            raw = "".join(b.text for b in resp.content if b.type == "text")
        else:
            from openai import AsyncOpenAI  # noqa: PLC0415 (moteur optionnel)

            if name == "cerebras":
                client = AsyncOpenAI(api_key=settings.cerebras_api_key, base_url=settings.cerebras_base_url,
                                     timeout=TIMEOUT_SECONDS, max_retries=0)
                model = settings.cerebras_model
            else:
                client = llm_override.openai_client(timeout=TIMEOUT_SECONDS, max_retries=0)
                model = llm_override.openai_model(settings.openai_model)
            resp = await client.chat.completions.create(
                model=model,
                max_completion_tokens=MAX_TOKENS,
                messages=[{"role": "system", "content": SYSTEM}, {"role": "user", "content": user}],
            )
            raw = resp.choices[0].message.content or ""
    except LlmUnavailable:
        raise
    except Exception as exc:  # moteur injoignable : pas de suggestion, jamais d'erreur à l'écran
        raise LlmUnavailable(llm_override.note_failure(exc)) from exc
    return CompleteResponse(completion=clean(req.text, raw), engine=name)
