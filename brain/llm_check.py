"""Test d'un fournisseur d'IA avant enregistrement (SF-29, lot 5).

``POST /api/llm/check`` fait un appel minimal avec la sélection de la requête (en-têtes
``X-LLM-*``) et répond si le fournisseur, la clé et le modèle sont acceptés. Rien n'est gardé.
Les messages sont en français et ne contiennent jamais la clé.
"""

import logging

from fastapi import APIRouter, Depends
from fastapi.responses import JSONResponse

import claude_client
import llm_override
from security import verify_api_key

logger = logging.getLogger("llm-check")
router = APIRouter(prefix="/api/llm", tags=["LLM"])

CHECK_TIMEOUT = 15.0

KEY_REFUSED = ("LLM_KEY_REFUSED", "La clé du fournisseur est refusée.")
MODEL_REFUSED = ("LLM_MODEL_REFUSED", "Le modèle demandé n'existe pas chez ce fournisseur.")
CREDIT_EXHAUSTED = ("LLM_CREDIT_EXHAUSTED", "Le compte n'a plus de crédit chez ce fournisseur.")
UNAVAILABLE = ("LLM_UNAVAILABLE", "Le fournisseur ne répond pas pour le moment. Réessayez plus tard.")
NOT_SELECTED = ("LLM_NOT_SELECTED", "Aucun fournisseur à tester.")


def classify(exc: Exception, api_key: str) -> tuple[str, str]:
    """Traduit une erreur du SDK en code Atlas, sans jamais recopier la clé."""
    logger.warning("Test de fournisseur en échec : %s", type(exc).__name__)
    status = getattr(exc, "status_code", None)
    text = str(exc)
    if api_key and api_key in text:
        text = text.replace(api_key, llm_override.REDACTED)
    code = llm_override.failure_code(exc)
    for known in (KEY_REFUSED, MODEL_REFUSED, CREDIT_EXHAUSTED):
        if code == known[0]:
            return known
    if status == 400 and "model" in text.lower():
        return MODEL_REFUSED
    return UNAVAILABLE


async def probe(ov: llm_override.Override) -> str:
    """Un appel minimal avec le moteur de la sélection ; renvoie le modèle utilisé."""
    if ov.provider == "anthropic":
        model = claude_client.model_name()
        client = claude_client._client(CHECK_TIMEOUT)
        await client.messages.create(model=model, max_tokens=5, messages=[{"role": "user", "content": "ping"}])
        return model
    client = llm_override.openai_client(timeout=CHECK_TIMEOUT, max_retries=0)
    model = llm_override.openai_model("")
    await client.chat.completions.create(
        model=model, max_completion_tokens=5, messages=[{"role": "user", "content": "ping"}]
    )
    return model


@router.post("/check", dependencies=[Depends(verify_api_key)])
async def check():
    ov = llm_override.current()
    if ov is None:
        return JSONResponse(status_code=422, content={"code": NOT_SELECTED[0], "message": NOT_SELECTED[1]})
    try:
        model = await probe(ov)
    except Exception as exc:  # noqa: BLE001 (toute erreur du fournisseur devient un code)
        code, message = classify(exc, ov.api_key)
        return JSONResponse(status_code=422, content={"code": code, "message": message})
    return {"ok": True, "model": model}
