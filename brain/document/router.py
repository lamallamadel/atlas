from fastapi import APIRouter, Depends, HTTPException

from document import clauses as clause_drafting
from pydantic import BaseModel

from llm.gateway import LlmUnavailable
from security import verify_api_key
import logging
import time


logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("document-service")

router = APIRouter()


class ContractRequest(BaseModel):
    dossier_id: int
    buyer_name: str | None = None
    seller_name: str | None = None
    property_address: str | None = None
    agreed_price: float | None = None

class ContractResponse(BaseModel):
    content: str
    status: str

@router.post("/api/document/generate-contract", response_model=ContractResponse)
async def generate_contract(req: ContractRequest, _: str = Depends(verify_api_key)):
    start = time.time()
    
    # 2. CORRECTION LOGIQUE : Utilisation de "is not None" pour ne pas ignorer le prix 0
    # Formatage : 2500000.00 -> 2 500 000,00 €
    if req.agreed_price is not None:
        price_str = f"{req.agreed_price:,.2f}".replace(",", " ").replace(".", ",") + " €"
    else:
        price_str = "________ €"
        
    # 3. CORRECTION LOGIQUE : Garde la valeur si elle est explicite (même vide)
    buyer = req.buyer_name if req.buyer_name is not None else "M./Mme _____________________"
    seller = req.seller_name if req.seller_name is not None else "M./Mme _____________________"
    address = req.property_address if req.property_address is not None else "________________________________"
    
    content = f"""# COMPROMIS DE VENTE
    
**Entre les soussignés :**
LE VENDEUR : {seller}
ET
L'ACQUÉREUR : {buyer}

**IL A ÉTÉ CONVENU CE QUI SUIT :**
Le vendeur vend à l'acquéreur le bien immobilier situé à l'adresse suivante :
{address}

**PRIX AINSI CONVENU :**
La présente vente est consentie et acceptée moyennant le prix principal de : {price_str}

*Ceci est un document généré automatiquement par l'IA Atlas. Il doit être relu et validé par un conseiller juridique avant signature.*
    """
    
    logger.info(f"Contract generated for Dossier {req.dossier_id} ({round((time.time()-start)*1000)}ms)")
    return ContractResponse(content=content, status="DRAFT_GENERATED")

@router.get("/api/document/capabilities")
async def capabilities(_: str = Depends(verify_api_key)):
    """Un LLM est réglé : la rédaction des clauses peut être proposée."""
    return {"clauses": clause_drafting.engine() is not None}


@router.post("/api/document/draft-clauses", response_model=clause_drafting.ClausesResponse)
async def draft_clauses(req: clause_drafting.ClausesRequest, _: str = Depends(verify_api_key)):
    try:
        return await clause_drafting.draft(req)
    except LlmUnavailable:
        raise HTTPException(status_code=503, detail="LLM_UNAVAILABLE")
