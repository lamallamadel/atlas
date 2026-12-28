"""Suggestion au Tab d'Atlas IA : la suite probable de la question que l'agent tape.

Le modèle ne reçoit que le début de la question et la page ouverte (aucune donnée d'agence, aucun
outil) : il ne peut donc rien révéler. Réponse courte (une douzaine de mots au plus), vide quand
rien d'utile ne vient. Le serveur Atlas décide si l'agence veut cette suggestion par le modèle.
"""

from __future__ import annotations

import re

from pydantic import BaseModel, Field

from llm import gateway

TIMEOUT_SECONDS = 8
MAX_TOKENS = 40
MAX_WORDS = 14

SYSTEM = """Tu complètes la question qu'un agent immobilier tape dans l'assistant de son CRM (Atlas, au Maroc).
Donne seulement la suite du texte, sans répéter ce qui est déjà tapé, en français, 14 mots au plus.
Pas de nom de client, de prix, de date ou d'adresse que le texte ne contient pas déjà.
Un repère comme [client 1] remplace un nom : garde-le tel quel.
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
    """Moteur absent ou injoignable : :class:`gateway.LlmUnavailable`, jamais d'erreur à l'écran."""
    user = f"Page ouverte : {req.context}\n\nTexte tapé : {req.text}" if req.context else f"Texte tapé : {req.text}"
    question = [{"role": "user", "content": user}]
    answer, name = await gateway.chat(
        SYSTEM,
        lambda: question,
        lambda: [{"role": "system", "content": SYSTEM}, *question],
        max_tokens=MAX_TOKENS,
        timeout=TIMEOUT_SECONDS,
        retries=0,
    )
    return CompleteResponse(completion=clean(req.text, answer.text or ""), engine=name)
