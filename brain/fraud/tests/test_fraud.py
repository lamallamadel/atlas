import pytest
from fastapi.testclient import TestClient

import sys
import os

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from main import app, settings

settings.api_key = "test-key"

client = TestClient(app)
HEADERS = {"X-API-Key": "test-key"}


def test_health():
    resp = client.get("/health")
    assert resp.status_code == 200
    assert resp.json()["status"] == "ok"


def test_prix_normal_sain():
    resp = client.post(
        "/api/fraud/analyser",
        json={
            "titre": "Appartement Casablanca",
            "prix": 2_000_000,
            "surface": 100,
            "ville": "Casablanca",
        },
        headers=HEADERS,
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["statut"] == "SAIN"
    assert data["score_fraude"] < 25


def test_prix_tres_bas_frauduleux():
    resp = client.post(
        "/api/fraud/analyser",
        json={"titre": "Annonce suspecte", "prix": 1000, "surface": 100},
        headers=HEADERS,
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["statut"] in ("SUSPECT", "FRAUDULEUX")
    assert data["score_fraude"] >= 25
    assert len(data["alertes"]) > 0


def test_prix_extremement_bas_frauduleux():
    resp = client.post(
        "/api/fraud/analyser",
        json={"titre": "Arnaque évidente", "prix": 100, "surface": 80},
        headers=HEADERS,
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["statut"] == "FRAUDULEUX"
    assert data["score_fraude"] >= 60


def test_vendeur_nouveau_alerte():
    resp = client.post(
        "/api/fraud/analyser",
        json={
            "titre": "Offre douteuse",
            "prix": 50_000,
            "surface": 50,
            "vendeur_nouveau": True,
        },
        headers=HEADERS,
    )
    assert resp.status_code == 200
    data = resp.json()
    assert any("historique" in a for a in data["alertes"])


def test_incoh_ville_casablanca():
    resp = client.post(
        "/api/fraud/analyser",
        json={
            "titre": "Appart Casa trop bon marché",
            "prix": 100_000,
            "surface": 100,
            "ville": "Casablanca",
        },
        headers=HEADERS,
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["statut"] in ("SUSPECT", "FRAUDULEUX")


def test_studio_surface_incoh():
    resp = client.post(
        "/api/fraud/analyser",
        json={
            "titre": "Studio géant",
            "prix": 500_000,
            "surface": 120,
            "type_bien": "STUDIO",
        },
        headers=HEADERS,
    )
    assert resp.status_code == 200
    data = resp.json()
    assert len(data["alertes"]) > 0


def test_api_key_invalide():
    resp = client.post(
        "/api/fraud/analyser",
        json={"titre": "Test", "prix": 100_000, "surface": 50},
        headers={"X-API-Key": "wrong-key"},
    )
    assert resp.status_code == 403


def test_prix_negatif():
    resp = client.post(
        "/api/fraud/analyser",
        json={"titre": "Test", "prix": -100, "surface": 50},
        headers=HEADERS,
    )
    assert resp.status_code == 422


def test_surface_nulle():
    resp = client.post(
        "/api/fraud/analyser",
        json={"titre": "Test", "prix": 100_000, "surface": 0},
        headers=HEADERS,
    )
    assert resp.status_code == 422


# ─── Locations : un loyer n'est pas un prix de vente ─────────────────────────


def _analyser(**corps):
    resp = client.post("/api/fraud/analyser", json=corps, headers=HEADERS)
    assert resp.status_code == 200
    return resp.json()


@pytest.mark.parametrize("operation", ["RENT", "RENTAL", "LEASE", "SEASONAL", "rent"])
def test_loyer_normal_n_est_pas_une_fraude(operation):
    data = _analyser(titre="Studio meublé", prix=4500, surface=38, ville="Tanger", transaction=operation)
    assert data["statut"] == "SAIN"
    assert data["score_fraude"] == 0
    assert data["alertes"] == []


def test_loyer_rond_de_10000_n_est_pas_suspect():
    data = _analyser(titre="Villa à louer", prix=10_000, surface=200, ville="Tanger", transaction="RENT")
    assert data["score_fraude"] == 0


def test_operation_envoyee_dans_l_ancien_champ():
    """Un backend pas encore à jour met l'opération dans type_bien."""
    data = _analyser(titre="Studio meublé", prix=4500, surface=38, ville="Tanger", type_bien="RENT")
    assert data["statut"] == "SAIN"


def test_vente_au_meme_prix_reste_frauduleuse():
    data = _analyser(titre="Riad", prix=300_000, surface=180, ville="Tanger", transaction="SALE")
    assert data["statut"] == "FRAUDULEUX"
    assert data["score_fraude"] == 60


def test_location_garde_les_controles_de_surface():
    data = _analyser(titre="Studio", prix=5000, surface=75, ville="Tanger", transaction="RENT", type_bien="STUDIO")
    assert data["score_fraude"] == 15
