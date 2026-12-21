import pytest
from fastapi.testclient import TestClient

import document.clauses as clauses
from main import app, settings

client = TestClient(app)
HEADERS = {"X-API-Key": settings.api_key}


@pytest.fixture(autouse=True)
def no_engines(monkeypatch):
    monkeypatch.setattr(settings, "openai_enabled", False)
    monkeypatch.setattr(settings, "ollama_enabled", False)
    monkeypatch.setattr(settings, "cerebras_enabled", False)
    monkeypatch.setattr(settings, "anthropic_enabled", False)


def test_sans_llm_rien_n_est_propose():
    assert client.get("/api/document/capabilities", headers=HEADERS).json() == {"clauses": False}
    r = client.post("/api/document/draft-clauses", headers=HEADERS, json={"points": "cuisine équipée laissée"})
    assert r.status_code == 503
    assert r.json()["detail"] == "LLM_UNAVAILABLE"


def test_clef_obligatoire():
    assert client.post("/api/document/draft-clauses", json={"points": "x"}).status_code in (401, 403)


def test_ollama_redige_et_les_regles_sont_dans_la_consigne(monkeypatch):
    monkeypatch.setattr(settings, "ollama_enabled", True)
    seen = {}

    async def fake(req):
        seen["user"] = clauses._user(req)
        return clauses._clean({"clauses": [" Le vendeur laisse la cuisine équipée. ", ""]})

    monkeypatch.setattr(clauses, "_ollama", fake)
    assert client.get("/api/document/capabilities", headers=HEADERS).json() == {"clauses": True}
    r = client.post("/api/document/draft-clauses", headers=HEADERS,
                    json={"points": "- cuisine équipée laissée", "context": "Appartement, Tanger"})
    assert r.status_code == 200
    assert r.json() == {"clauses": ["Le vendeur laisse la cuisine équipée."], "engine": "ollama"}
    assert "cuisine équipée laissée" in seen["user"]
    assert "n'ajoute aucun" in clauses.SYSTEM and "[à préciser]" in clauses.SYSTEM


def test_reponse_illisible_du_modele_donne_503(monkeypatch):
    monkeypatch.setattr(settings, "ollama_enabled", True)

    async def broken(req):
        return clauses._clean({"autre": 1})

    monkeypatch.setattr(clauses, "_ollama", broken)
    r = client.post("/api/document/draft-clauses", headers=HEADERS, json={"points": "x"})
    assert r.status_code == 503


def test_points_obligatoires_et_bornes():
    assert client.post("/api/document/draft-clauses", headers=HEADERS, json={"points": ""}).status_code == 422
    assert client.post("/api/document/draft-clauses", headers=HEADERS, json={"points": "x" * 4001}).status_code == 422
