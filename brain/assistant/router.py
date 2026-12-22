from fastapi import APIRouter, Depends, HTTPException

from assistant import turn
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
    except turn.LlmUnavailable as exc:
        raise HTTPException(status_code=503, detail="LLM_UNAVAILABLE") from exc
