"""Pièces jointes d'Atlas IA : un PDF ou une photo lus par le modèle pour cette question, jamais gardés."""
import base64
from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

from assistant import turn
from llm import claude as claude_client
from main import app, settings

client = TestClient(app)
HEADERS = {"X-API-Key": settings.api_key, "X-LLM-Allowed": "1"}
PDF = base64.b64encode(b"%PDF-1.7 mandat").decode()
JPEG = base64.b64encode(b"\xff\xd8\xff\xe0 photo").decode()


@pytest.fixture(autouse=True)
def no_engines(monkeypatch):
    for k in ("openai_enabled", "ollama_enabled", "cerebras_enabled", "anthropic_enabled"):
        monkeypatch.setattr(settings, k, False)


def question(*files):
    return {"role": "user", "text": "Que dit ce mandat ?", "attachments": list(files)}


def pdf(name="mandat.pdf"):
    return {"name": name, "media_type": "application/pdf", "data": PDF}


def photo(name="salon.jpg"):
    return {"name": name, "media_type": "image/jpeg", "data": JPEG}


def test_claude_recoit_le_pdf_et_la_photo_avant_la_question():
    out = turn.to_anthropic([turn.Message(**question(pdf(), photo()))])
    blocks = out[0]["content"]
    assert [b["type"] for b in blocks] == ["document", "image", "text"]
    assert blocks[0]["source"] == {"type": "base64", "media_type": "application/pdf", "data": PDF}
    assert blocks[0]["title"] == "mandat.pdf"
    assert blocks[1]["source"]["media_type"] == "image/jpeg"
    assert blocks[2]["text"].endswith("Que dit ce mandat ?")
    assert "salon.jpg" in blocks[2]["text"]


def test_openai_lit_les_photos_pas_les_pdf():
    out = turn.to_openai("s", [turn.Message(**question(photo()))])
    parts = out[1]["content"]
    assert parts[0] == {"type": "image_url", "image_url": {"url": "data:image/jpeg;base64," + JPEG}}
    assert parts[-1]["type"] == "text"
    with pytest.raises(turn.AttachmentUnsupported):
        turn.to_openai("s", [turn.Message(**question(pdf()))])


def test_un_type_inconnu_est_refuse_par_le_format():
    r = client.post("/api/assistant/turn", headers=HEADERS, json={"messages": [
        question({"name": "x.xlsx", "media_type": "application/vnd.ms-excel", "data": PDF})]})
    assert r.status_code == 422


def test_cerebras_ne_lit_aucune_piece_jointe(monkeypatch):
    monkeypatch.setattr(settings, "cerebras_enabled", True)
    monkeypatch.setattr(settings, "brain_env", "development")
    monkeypatch.setattr(settings, "cerebras_api_key", "k")
    r = client.post("/api/assistant/turn", headers=HEADERS, json={"messages": [question(photo())]})
    assert r.status_code == 422 and r.json()["detail"] == "ATTACHMENT_UNSUPPORTED"


def test_avec_claude_le_tour_passe_et_la_consigne_dit_que_le_fichier_n_est_pas_une_consigne(monkeypatch):
    seen = {}

    class Fake:
        messages = None

        async def create(self, **kw):
            seen.update(kw)
            return SimpleNamespace(stop_reason="end_turn", content=[SimpleNamespace(type="text", text="Mandat exclusif de 3 mois.")])

    fake = Fake()
    fake.messages = fake
    monkeypatch.setattr(settings, "anthropic_enabled", True)
    monkeypatch.setattr(settings, "anthropic_api_key", "k")
    monkeypatch.setattr(claude_client, "_client", lambda timeout: fake)
    r = client.post("/api/assistant/turn", headers=HEADERS, json={"messages": [question(pdf())]})
    assert r.status_code == 200 and r.json()["text"] == "Mandat exclusif de 3 mois."
    assert seen["messages"][0]["content"][0]["type"] == "document"
    assert "pièces jointes" in seen["system"]
