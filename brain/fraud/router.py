from fastapi import APIRouter, Depends
from pydantic import BaseModel, field_validator

from security import verify_api_key
from typing import Optional
import logging
import time

# ─── Logging ─────────────────────────────────────────────────────────────────

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("fraud-service")

# ─── App ─────────────────────────────────────────────────────────────────────

router = APIRouter()


# ─── Modèles ─────────────────────────────────────────────────────────────────


class FraudRequest(BaseModel):
    titre: str
    prix: float
    surface: float
    ville: Optional[str] = None
    type_bien: Optional[str] = None
    # SALE, RENT… : un loyer ne se compare pas à un prix de vente au m²
    transaction: Optional[str] = None
    vendeur_nouveau: Optional[bool] = False

    @field_validator("prix")
    def prix_positif(cls, v):
        if v <= 0:
            raise ValueError("Le prix doit être positif")
        return v

    @field_validator("surface")
    def surface_positive(cls, v):
        if v <= 0:
            raise ValueError("La surface doit être positive")
        return v


class FraudResponse(BaseModel):
    titre: str
    statut: str  # SAIN | SUSPECT | FRAUDULEUX
    score_fraude: int  # 0-100 (0 = propre, 100 = fraude certaine)
    alertes: list[str]
    details: dict


# ─── Références prix/m² minimum par ville (MAD) ──────────────────────────────

PRIX_M2_MIN_MARCHE = {
    "casablanca": 8000,
    "marrakech": 7000,
    "rabat": 6000,
    "tanger": 5000,
    "agadir": 4000,
    "fes": 4000,
    "meknes": 3000,
}

PRIX_M2_SUSPECT_GLOBAL = 2000  # En dessous de ce seuil n'importe où → suspect
PRIX_M2_FRAUDE_GLOBALE = 500  # En dessous → très probablement frauduleux


LOCATIONS = {"RENT", "RENTAL", "LEASE", "SEASONAL"}


def est_location(req: FraudRequest) -> bool:
    # type_bien : ancien champ où le backend mettait l'opération
    return any((v or "").strip().upper() in LOCATIONS for v in (req.transaction, req.type_bien))


# ─── Algorithme de détection de fraude ───────────────────────────────────────


def analyser_fraude(req: FraudRequest) -> FraudResponse:
    score_fraude = 0
    alertes = []
    details = {}

    prix_m2 = req.prix / req.surface
    details["prix_m2"] = round(prix_m2, 2)

    location = est_location(req)

    # Les seuils au m² sont des prix de vente : ils ne disent rien d'un loyer.
    # 1. Prix anormalement bas (seuils globaux)
    if location:
        pass
    elif prix_m2 < PRIX_M2_FRAUDE_GLOBALE:
        score_fraude += 60
        alertes.append(
            f"Prix/m² extrêmement bas ({prix_m2:.0f} MAD/m²) — possible fraude"
        )
        details["alerte_prix"] = "Prix quasi nul — très suspect"
    elif prix_m2 < PRIX_M2_SUSPECT_GLOBAL:
        score_fraude += 35
        alertes.append(
            f"Prix/m² très bas ({prix_m2:.0f} MAD/m²) — inférieur au minimum national"
        )
        details["alerte_prix"] = "Prix bien en dessous du minimum national"

    # 2. Incohérence prix/ville
    if req.ville and not location:
        ville_lower = req.ville.lower().strip()
        seuil_ville = PRIX_M2_MIN_MARCHE.get(ville_lower)
        if seuil_ville and prix_m2 < seuil_ville * 0.4:
            score_fraude += 25
            alertes.append(
                f"Prix/m² de {prix_m2:.0f} MAD/m² incohérent pour {req.ville} "
                f"(attendu ≥ {seuil_ville} MAD/m²)"
            )
            details["alerte_ville"] = f"Prix incohérent avec le marché de {req.ville}"

    # 3. Vendeur sans historique
    if req.vendeur_nouveau:
        score_fraude += 15
        alertes.append("Vendeur sans historique — risque accru")
        details["alerte_vendeur"] = "Premier dépôt d'annonce"

    # 4. Incohérence surface / type de bien
    if req.type_bien:
        type_upper = req.type_bien.upper()
        if type_upper == "STUDIO" and req.surface > 60:
            score_fraude += 15
            alertes.append(f"Studio de {req.surface} m² — surface incohérente")
            details["alerte_surface"] = "Studio trop grand"
        elif type_upper in ("APPARTEMENT", "STUDIO") and req.surface > 400:
            score_fraude += 10
            alertes.append(
                f"Surface de {req.surface} m² incohérente pour un {req.type_bien}"
            )
            details["alerte_surface"] = "Surface anormalement grande pour ce type"

    # 5. Prix suspicieusement rond (indicateur de test ou saisie fictive)
    if not location and req.prix in (1.0, 10.0, 100.0, 1000.0, 10000.0):
        score_fraude += 10
        alertes.append("Prix anormalement rond — possible saisie fictive")
        details["alerte_prix_rond"] = str(req.prix)

    score_fraude = min(score_fraude, 100)

    if score_fraude >= 60:
        statut = "FRAUDULEUX"
    elif score_fraude >= 25:
        statut = "SUSPECT"
    else:
        statut = "SAIN"

    if not alertes:
        details["resultat"] = "Aucune anomalie détectée"

    return FraudResponse(
        titre=req.titre,
        statut=statut,
        score_fraude=score_fraude,
        alertes=alertes,
        details=details,
    )


# ─── Endpoints ───────────────────────────────────────────────────────────────


@router.post("/api/fraud/analyser", response_model=FraudResponse)
def analyser(req: FraudRequest, _: str = Depends(verify_api_key)):
    start = time.time()
    result = analyser_fraude(req)
    logger.info(
        f"Fraud [{req.titre}] → {result.statut} ({result.score_fraude}/100) "
        f"({round((time.time()-start)*1000)}ms)"
    )
    return result
