"""Modèle gagné / perdu des dossiers (ADR 0014, ancien ``ml-service``).

Routes, corps et codes de réponse inchangés ; seule la clé du brain est devenue obligatoire.
Les fonctions sont synchrones : FastAPI les lance hors de la boucle, un entraînement ne bloque donc
pas les autres routes. Un seul entraînement à la fois.
"""

import logging
import threading

from fastapi import APIRouter, Depends
from fastapi.responses import JSONResponse

from conversion.prediction import FeatureVersionMismatch, PredictionService
from conversion.registry import ModelRegistry
from conversion.training import TrainingService
from security import verify_api_key

logger = logging.getLogger("brain.conversion")

router = APIRouter(dependencies=[Depends(verify_api_key)])

model_registry = ModelRegistry()
prediction_service = PredictionService(model_registry)
training_service = TrainingService(model_registry)

_training = threading.Lock()


def _error(status: int, message: str, code: str | None = None) -> JSONResponse:
    body = {"error": message}
    if code:
        body["code"] = code
    return JSONResponse(body, status_code=status)


def _failed(what: str, e: Exception) -> JSONResponse:
    """Le détail reste dans le journal du service, jamais dans la réponse."""
    logger.error("%s : %s", what, e, exc_info=True)
    return _error(500, f"{what} : échec, voir le journal du brain")


@router.post("/api/v1/predict")
def predict(data: dict | None = None):
    if not data or "features" not in data:
        return _error(400, "Missing features")
    try:
        return prediction_service.predict(
            data["features"], data.get("org_id", "default"), data.get("feature_version")
        )
    except FeatureVersionMismatch as e:
        logger.warning("Prédiction refusée : %s", e)
        return _error(409, "The model was trained with another feature version", "FEATURE_VERSION_MISMATCH")
    except (FileNotFoundError, ValueError) as e:
        logger.info("Pas de modèle : %s", e)
        return _error(404, "No active model", "NO_MODEL")
    except Exception as e:  # noqa: BLE001
        return _failed("Prédiction", e)


@router.post("/api/v1/predict/batch")
def predict_batch(data: dict | None = None):
    if not data or "batch" not in data:
        return _error(400, "Missing batch data")
    try:
        results = prediction_service.predict_batch(
            data["batch"], data.get("org_id", "default"), data.get("feature_version")
        )
        return {"predictions": results, "count": len(results)}
    except Exception as e:  # noqa: BLE001
        return _failed("Prédiction par lot", e)


@router.post("/api/v1/model/train")
def train_model(data: dict | None = None):
    data = data or {}
    if not isinstance(data.get("samples"), list):
        return _error(400, "samples (list of {features, label}) is required")
    if not _training.acquire(blocking=False):
        return _error(409, "A training is already running", "TRAINING_RUNNING")
    try:
        return training_service.train_model(
            data.get("org_id", "default"),
            data["samples"],
            data.get("feature_version"),
            tuple(data.get("classes") or ("won", "lost")),
        )
    except Exception as e:  # noqa: BLE001
        return _failed("Entraînement", e)
    finally:
        _training.release()


# Modèle d'absences aux rendez-vous (SF-27, A17) : même entraînement, même barrière de qualité.
NO_SHOW = "platform-no-show"


@router.post("/api/v1/model/train/no-show")
def train_no_show(data: dict | None = None):
    return train_model({**(data or {}), "org_id": NO_SHOW, "classes": ["no_show", "held"]})


@router.post("/api/v1/model/predict/no-show")
def predict_no_show(data: dict | None = None):
    result = predict({**(data or {}), "org_id": NO_SHOW})
    if isinstance(result, JSONResponse):
        return result
    return {
        "probability": result["conversion_probability"],
        "base_rate": result["base_rate"],
        "model_version": result["model_version"],
    }


@router.get("/api/v1/model/info")
def model_info(org_id: str = "default"):
    try:
        return model_registry.get_model_info(org_id)
    except Exception as e:  # noqa: BLE001
        return _failed("Informations du modèle", e)


@router.get("/api/v1/model/versions")
def list_versions(org_id: str = "default"):
    try:
        return {"versions": model_registry.list_versions(org_id)}
    except Exception as e:  # noqa: BLE001
        return _failed("Versions du modèle", e)


@router.post("/api/v1/model/rollback")
def rollback_model(data: dict | None = None):
    data = data or {}
    if not data.get("version"):
        return _error(400, "Missing version")
    try:
        return model_registry.rollback_to_version(data.get("org_id", "default"), data["version"])
    except Exception as e:  # noqa: BLE001
        return _failed("Retour à une version", e)


@router.get("/api/v1/model/feature-importance")
def feature_importance(org_id: str = "default"):
    try:
        return prediction_service.get_feature_importance(org_id)
    except Exception as e:  # noqa: BLE001
        return _failed("Importance des variables", e)
