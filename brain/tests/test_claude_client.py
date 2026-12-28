"""Moteur Claude (Anthropic) : coupé par défaut, requête bien formée, branché dans chaque module.

Aucun appel réseau : le client Anthropic est remplacé par un faux.
"""

import asyncio
import json
from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

from llm import claude as claude_client
import document.clauses as clauses
import match.extract as extract
import match.pitch as pitch
import vision.providers as providers
from llm import gateway
from main import app, settings

HEADERS = {"X-API-Key": settings.api_key, "X-LLM-Allowed": "1"}


class FakeMessages:
    def __init__(self, text: str = "{}", stop_reason: str = "end_turn"):
        self.text = text
        self.stop_reason = stop_reason
        self.calls: list[dict] = []

    async def create(self, **kwargs):
        self.calls.append(kwargs)
        return SimpleNamespace(
            stop_reason=self.stop_reason,
            content=[SimpleNamespace(type="thinking", thinking=""), SimpleNamespace(type="text", text=self.text)],
        )


def fake_client(monkeypatch, messages: FakeMessages) -> None:
    monkeypatch.setattr(claude_client, "_client", lambda timeout: SimpleNamespace(messages=messages))


@pytest.fixture(autouse=True)
def only_claude(monkeypatch):
    monkeypatch.setattr(settings, "openai_enabled", False)
    monkeypatch.setattr(settings, "ollama_enabled", False)
    monkeypatch.setattr(settings, "cerebras_enabled", False)
    monkeypatch.setattr(settings, "anthropic_enabled", True)
    monkeypatch.setattr(settings, "anthropic_api_key", "test-anthropic-key")


# ─── Réglages ────────────────────────────────────────────────────────────────

def test_coupe_par_defaut():
    from config import Settings

    s = Settings()
    assert s.anthropic_enabled is False
    assert s.anthropic_api_key == ""
    assert s.anthropic_model == "claude-haiku-5-5"


def test_allume_seulement_avec_la_cle(monkeypatch):
    assert claude_client.enabled()
    monkeypatch.setattr(settings, "anthropic_api_key", "")
    assert not claude_client.enabled()
    monkeypatch.setattr(settings, "anthropic_api_key", "k")
    monkeypatch.setattr(settings, "anthropic_enabled", False)
    assert not claude_client.enabled()


def test_sante_indique_le_moteur():
    body = TestClient(app).get("/health").json()
    assert body["llm"]["anthropic"] is True


# ─── Requête ─────────────────────────────────────────────────────────────────

SCHEMA = {"type": "object", "properties": {"a": {"type": "integer"}}, "required": ["a"], "additionalProperties": False}


def test_requete_json_contrainte_sans_temperature(monkeypatch):
    msgs = FakeMessages('{"a": 1}')
    fake_client(monkeypatch, msgs)
    out = asyncio.run(claude_client.json_completion("bonjour", SCHEMA, system="consigne"))
    assert out == {"a": 1}
    call = msgs.calls[0]
    assert call["model"] == "claude-haiku-5-5"
    assert call["system"] == "consigne"
    assert call["messages"] == [{"role": "user", "content": "bonjour"}]
    assert call["output_config"] == {"effort": "low", "format": {"type": "json_schema", "schema": SCHEMA}}
    # Refusés par l'API récente : jamais envoyés.
    assert not {"temperature", "top_p", "top_k"} & set(call)


@pytest.mark.parametrize("stop", ["refusal", "max_tokens"])
def test_refus_ou_reponse_coupee_sont_des_erreurs(monkeypatch, stop):
    fake_client(monkeypatch, FakeMessages('{"a": 1}', stop_reason=stop))
    with pytest.raises(claude_client.ClaudeError):
        asyncio.run(claude_client.json_completion("x", SCHEMA))


def test_bloc_image():
    assert claude_client.image_block(None, "QUJD", "image/png") == {
        "type": "image", "source": {"type": "base64", "media_type": "image/png", "data": "QUJD"}}
    assert claude_client.image_block("https://x.test/a.jpg", None, "image/jpeg") == {
        "type": "image", "source": {"type": "url", "url": "https://x.test/a.jpg"}}


# ─── Branchement dans les modules ────────────────────────────────────────────

def test_vision_lit_la_photo_avec_claude(monkeypatch):
    msgs = FakeMessages(json.dumps({"is_property_photo": True, "room_type": "salon"}))
    fake_client(monkeypatch, msgs)
    assert providers.engines_enabled() == ["anthropic"]
    analysis, engine = asyncio.run(providers.analyze_photo(None, "QUJD", "image/jpeg", {"ville": "Tanger"}))
    assert engine == "anthropic" and analysis.room_type == "salon"
    content = msgs.calls[0]["messages"][0]["content"]
    assert content[0]["type"] == "image" and content[0]["source"]["data"] == "QUJD"
    assert "Tanger" in content[1]["text"]


def test_vision_modele_dedie(monkeypatch):
    monkeypatch.setattr(settings, "anthropic_vision_model", "claude-sonnet-5-5")
    msgs = FakeMessages(json.dumps({"is_property_photo": True, "room_type": "cuisine"}))
    fake_client(monkeypatch, msgs)
    asyncio.run(providers.analyze_photo(None, "QUJD", "image/jpeg", None))
    assert msgs.calls[0]["model"] == "claude-sonnet-5-5"


def test_description_avec_claude(monkeypatch):
    fake_client(monkeypatch, FakeMessages('{"description": " Bel appartement. "}'))
    assert asyncio.run(providers.generate_description({"ville": "Tanger"}, "fr")) == ("Bel appartement.", "anthropic")


def test_clauses_avec_claude(monkeypatch):
    msgs = FakeMessages('{"clauses": ["Le vendeur laisse la cuisine équipée."]}')
    fake_client(monkeypatch, msgs)
    client = TestClient(app)
    assert client.get("/api/document/capabilities", headers=HEADERS).json() == {"clauses": True}
    r = client.post("/api/document/draft-clauses", headers=HEADERS, json={"points": "- cuisine équipée laissée"})
    assert r.status_code == 200
    assert r.json() == {"clauses": ["Le vendeur laisse la cuisine équipée."], "engine": "anthropic"}
    assert msgs.calls[0]["system"] == clauses.SYSTEM


def test_clauses_refus_donne_503(monkeypatch):
    fake_client(monkeypatch, FakeMessages("{}", stop_reason="refusal"))
    r = TestClient(app).post("/api/document/draft-clauses", headers=HEADERS, json={"points": "x"})
    assert r.status_code == 503


def test_criteres_avec_claude(monkeypatch):
    msgs = FakeMessages('{"ok": true}')
    fake_client(monkeypatch, msgs)
    assert gateway.engines() == ["anthropic"]
    assert asyncio.run(extract._call_llm("texte")) == ({"ok": True}, "anthropic")
    assert msgs.calls[0]["output_config"]["format"]["schema"] == extract.EXTRACTION_SCHEMA


def test_message_de_proposition_avec_claude(monkeypatch):
    fake_client(monkeypatch, FakeMessages('{"message": " Bonjour Salma "}'))
    assert asyncio.run(pitch._call_llm("consigne")) == ("Bonjour Salma", "anthropic")


def test_panne_de_claude_retombe_sur_les_regles(monkeypatch):
    class Boom:
        async def create(self, **kwargs):
            raise RuntimeError("réseau")

    monkeypatch.setattr(claude_client, "_client", lambda timeout: SimpleNamespace(messages=Boom()))
    assert asyncio.run(extract._call_llm("texte")) is None
    assert asyncio.run(pitch._call_llm("consigne")) is None
