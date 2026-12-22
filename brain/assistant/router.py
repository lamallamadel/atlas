from fastapi import APIRouter, Depends, HTTPException

from assistant import complete, turn
from security import verify_api_key

router = APIRouter()


@router.get("/api/assistant/capabilities")
async def capabilities(_: str = Depends(verify_api_key)):
    """Un moteur est réglé : l'assistant peut répondre."""
    return {"assistant": turn.engine() is not None, "engine": turn.engine()}


@router.post("/api/assistant/turn", response_model=turn.TurnResponse)
async def assistant_turn(req: turn.TurnRequest, _: str = Depends(verify_api_key)):
    try:
        return await turn.run(req)
    except turn.AttachmentUnsupported as exc:
        raise HTTPException(status_code=422, detail="ATTACHMENT_UNSUPPORTED") from exc
    except turn.LlmUnavailable as exc:
        raise HTTPException(status_code=503, detail="LLM_UNAVAILABLE") from exc


@router.post("/api/assistant/complete", response_model=complete.CompleteResponse)
async def assistant_complete(req: complete.CompleteRequest, _: str = Depends(verify_api_key)):
    """Suite proposée au Tab ; 503 sans moteur (le serveur Atlas reprend alors la suggestion sans IA)."""
    try:
        return await complete.run(req)
    except turn.LlmUnavailable as exc:
        raise HTTPException(status_code=503, detail="LLM_UNAVAILABLE") from exc
