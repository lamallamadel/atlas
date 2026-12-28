from contextlib import asynccontextmanager
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
import logging
import threading

from config import settings
from llm.override import LlmOverrideMiddleware
from llm.check import router as llm_check_router
from assistant.router import router as assistant_router
from conversion.router import router as conversion_router
from document.router import router as document_router
from dupli.router import router as dupli_router, get_model as get_dupli_model
from fraud.router import router as fraud_router
from match.router import router as match_router
from nego.router import router as nego_router
from proposal.router import router as proposal_router
from scoring.router import router as scoring_router
from vision.router import router as vision_router

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("brain.main")


def _preload_dupli_model():
    try:
        get_dupli_model()
    except Exception as e:  # le module dupli reste utilisable, il réessaiera au premier appel
        logger.warning(f"Préchargement du modèle de doublons impossible : {e}")


@asynccontextmanager
async def lifespan(_: FastAPI):
    # Préchargement en arrière-plan : /health répond tout de suite,
    # le premier appel à /api/dupli n'attend pas le chargement du modèle.
    threading.Thread(target=_preload_dupli_model, daemon=True).start()
    yield


app = FastAPI(title="Atlas Brain Monolith", version="2.0.0", lifespan=lifespan)

# Fournisseur choisi par l'agence (en-têtes X-LLM-*, SF-29) : posé pour la seule durée de la requête.
app.add_middleware(LlmOverrideMiddleware)

app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.allowed_origins,
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

routers = [
    ("LLM", llm_check_router),
    ("Assistant", assistant_router),
    ("Conversion", conversion_router),
    ("Document", document_router),
    ("Duplication", dupli_router),
    ("Fraud", fraud_router),
    ("Match", match_router),
    ("Nego", nego_router),
    ("Proposal", proposal_router),
    ("Scoring", scoring_router),
    ("Vision", vision_router),
]

for name, r in routers:
    app.include_router(r, tags=[name])


@app.get("/health")
def root_health():
    return {
        "status": "ok",
        "version": "2.0.0",
        "service": "brain-monolith",
        "llm": {
            "openai": settings.openai_enabled,
            "anthropic": settings.anthropic_enabled,
            "cerebras": settings.cerebras_enabled,
            "ollama": settings.ollama_enabled,
        },
    }
