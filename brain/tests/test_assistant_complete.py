from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

from assistant import complete, turn
from llm import claude as claude_client
from main import app, settings

client = TestClient(app)
HEADERS = {"X-API-Key": settings.api_key, "X-LLM-Allowed": "1"}


@pytest.fixture(autouse=True)
def no_engines(monkeypatch):
    for k in ("openai_enabled", "ollama_enabled", "cerebras_enabled", "anthropic_enabled"):
        monkeypatch.setattr(settings, k, False)


class FakeAnthropic:
    def __init__(self, text):
        self.seen = {}
        self.text = text
        self.messages = self

    async def create(self, **kw):
        self.seen.update(kw)
        return SimpleNamespace(stop_reason="end_turn", content=[SimpleNamespace(type="text", text=self.text)])


def test_sans_moteur_503():
    r = client.post("/api/assistant/complete", headers=HEADERS, json={"text": "Quels dossiers"})
    assert r.status_code == 503


def test_clef_obligatoire():
    assert client.post("/api/assistant/complete", json={"text": "Quels"}).status_code in (401, 403)


def test_suite_courte_sans_outils_ni_donnees(monkeypatch):
    fake = FakeAnthropic(' « dois-je relancer cette semaine ? »')
    monkeypatch.setattr(settings, "anthropic_enabled", True)
    monkeypatch.setattr(settings, "anthropic_api_key", "k")
    monkeypatch.setattr(claude_client, "_client", lambda timeout: fake)
    r = client.post("/api/assistant/complete", headers=HEADERS,
                    json={"text": "Quels clients", "context": "Page ouverte : le dossier 12"})
    assert r.status_code == 200
    assert r.json() == {"completion": " dois-je relancer cette semaine ?", "engine": "anthropic"}
    assert "tools" not in fake.seen
    assert fake.seen["max_tokens"] == complete.MAX_TOKENS
    assert "Texte tapé : Quels clients" in fake.seen["messages"][0]["content"]


def test_nettoyage():
    assert complete.clean("Quels clients", "Quels clients dois-je appeler ?") == " dois-je appeler ?"
    assert complete.clean("Résume ", "le dossier") == "le dossier"
    assert complete.clean("Quels", "") == ""
    assert len(complete.clean("A", " ".join(["mot"] * 30)).split()) == complete.MAX_WORDS
