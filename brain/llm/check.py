"""Test d'un fournisseur d'IA avant enregistrement (SF-29, lot 5).

``POST /api/llm/check`` fait un appel minimal avec la sélection de la requête (en-têtes
``X-LLM-*``) et répond si le fournisseur, la clé et le modèle sont acceptés. Rien n'est gardé.
Les messages sont en français et ne contiennent jamais la clé.
"""

import asyncio
import json
import logging

from fastapi import APIRouter, Depends
from fastapi.responses import JSONResponse

from llm import cerebras as cerebras_client
from llm import claude as claude_client
from llm import override as llm_override
from llm import mistral
from security import verify_api_key

logger = logging.getLogger("llm-check")
router = APIRouter(prefix="/api/llm", tags=["LLM"])

CHECK_TIMEOUT = 15.0

KEY_REFUSED = ("LLM_KEY_REFUSED", "La clé du fournisseur est refusée.")
MODEL_REFUSED = ("LLM_MODEL_REFUSED", "Le modèle demandé n'existe pas chez ce fournisseur.")
CREDIT_EXHAUSTED = ("LLM_CREDIT_EXHAUSTED", "Le compte n'a plus de crédit chez ce fournisseur.")
UNSUITABLE = ("LLM_MODEL_UNSUITABLE", "Ce modèle ne convient pas aux fonctions d'Atlas.")
UNAVAILABLE = ("LLM_UNAVAILABLE", "Le fournisseur ne répond pas pour le moment. Réessayez plus tard.")
UNREACHABLE = ("LLM_UNREACHABLE", "Atlas n'arrive pas à joindre le fournisseur. Réessayez dans un instant.")
NOT_SELECTED = ("LLM_NOT_SELECTED", "Aucun fournisseur à tester.")


def _unreachable(exc: Exception) -> bool:
    """Connexion impossible (réseau, DNS). Un délai dépassé une fois connecté vient du fournisseur."""
    names = {c.__name__ for c in type(exc).__mro__}
    never_connected = type(exc.__cause__).__name__ == "ConnectTimeout"
    return "APIConnectionError" in names and ("APITimeoutError" not in names or never_connected)


def classify(exc: Exception) -> tuple[str, str]:
    """Traduit une erreur du SDK en code Atlas, sans jamais recopier la clé."""
    cause = exc.__cause__
    # Les types seulement : le texte d'une erreur peut recopier la clé.
    logger.warning(
        "Test de fournisseur en échec : %s%s", type(exc).__name__, f" ({type(cause).__name__})" if cause else ""
    )
    code = llm_override.failure_code(exc)
    for known in (KEY_REFUSED, MODEL_REFUSED, CREDIT_EXHAUSTED, UNSUITABLE):
        if code == known[0]:
            return known
    unreadable = isinstance(exc, (json.JSONDecodeError, claude_client.ClaudeError, cerebras_client.CerebrasError))
    if unreadable or getattr(exc, "status_code", None) in (400, 422):
        return UNSUITABLE
    return UNREACHABLE if _unreachable(exc) else UNAVAILABLE


PROBE_TOKENS = 1000
PROBE_SCHEMA = {
    "type": "object",
    "properties": {"ok": {"type": "boolean"}},
    "required": ["ok"],
    "additionalProperties": False,
}
PROBE_PROMPT = "Réponds {\"ok\": true}."


async def probe(ov: llm_override.Override) -> str:
    """Les deux usages d'Atlas avec le moteur choisi : réponse JSON (textes) et outils (assistant)."""
    messages = [{"role": "user", "content": PROBE_PROMPT}]
    if ov.provider == "anthropic":
        model = claude_client.model_name()
        client = claude_client._client(CHECK_TIMEOUT)
        await asyncio.gather(
            claude_client.json_completion(
                PROBE_PROMPT, PROBE_SCHEMA, max_tokens=PROBE_TOKENS, timeout=CHECK_TIMEOUT
            ),
            client.messages.create(
                model=model,
                max_tokens=PROBE_TOKENS,
                messages=messages,
                tools=[{"name": "noter", "description": "Note une réponse.", "input_schema": PROBE_SCHEMA}],
            ),
        )
        return model
    tools = [
        {
            "type": "function",
            "function": {"name": "noter", "description": "Note une réponse.", "parameters": PROBE_SCHEMA},
        }
    ]
    if ov.provider == cerebras_client.ENGINE:
        model = cerebras_client.model_name()
        client = cerebras_client._client(CHECK_TIMEOUT, 0)
        await asyncio.gather(
            cerebras_client.json_completion(
                PROBE_PROMPT, PROBE_SCHEMA, "controle", max_tokens=PROBE_TOKENS, timeout=CHECK_TIMEOUT, max_retries=0
            ),
            client.chat.completions.create(
                model=model, max_completion_tokens=PROBE_TOKENS, messages=messages, tools=tools
            ),
        )
        return model
    if ov.provider == mistral.ENGINE:
        client, model, limit = mistral.client(CHECK_TIMEOUT, 0), ov.model_or(""), "max_tokens"
    else:
        client = llm_override.openai_client(timeout=CHECK_TIMEOUT, max_retries=0)
        model, limit = llm_override.openai_model(""), "max_completion_tokens"
    common = {"model": model, limit: PROBE_TOKENS, "messages": messages}
    answer, _ = await asyncio.gather(
        client.chat.completions.create(
            **common,
            response_format={
                "type": "json_schema",
                "json_schema": {"name": "controle", "strict": True, "schema": PROBE_SCHEMA},
            },
        ),
        client.chat.completions.create(
            **common,
            tools=tools,
        ),
    )
    json.loads(answer.choices[0].message.content or "")
    return model


@router.post("/check", dependencies=[Depends(verify_api_key)])
async def check():
    ov = llm_override.current()
    if ov is None:
        return JSONResponse(status_code=422, content={"code": NOT_SELECTED[0], "message": NOT_SELECTED[1]})
    try:
        model = await probe(ov)
    except Exception as exc:  # noqa: BLE001 (toute erreur du fournisseur devient un code)
        code, message = classify(exc)
        return JSONResponse(status_code=422, content={"code": code, "message": message})
    return {"ok": True, "model": model}
