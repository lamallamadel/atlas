"""Moteur Cerebras (développement) : coupé par défaut, requête bien formée, branché dans chaque module.

Aucun appel réseau : le client compatible OpenAI est remplacé par un faux.
"""

import asyncio
import json
from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

from llm import cerebras as cerebras_client
import document.clauses as clauses
import match.extract as extract
import match.pitch as pitch
import vision.providers as providers
from llm import gateway
from main import app, settings
from vision.schemas import PHOTO_ANALYSIS_JSON_SCHEMA

HEADERS = {"X-API-Key": settings.api_key, "X-LLM-Allowed": "1"}


class FakeCompletions:
    def __init__(self, text: str = "{}", finish_reason: str = "stop"):
        self.text = text
        self.finish_reason = finish_reason
        self.calls: list[dict] = []

    async def create(self, **kwargs):
        self.calls.append(kwargs)
        msg = SimpleNamespace(content=self.text)
        return SimpleNamespace(choices=[SimpleNamespace(finish_reason=self.finish_reason, message=msg)])


def fake_client(monkeypatch, completions: FakeCompletions) -> None:
    client = SimpleNamespace(chat=SimpleNamespace(completions=completions))
    monkeypatch.setattr(cerebras_client, "_client", lambda timeout: client)


@pytest.fixture(autouse=True)
def only_cerebras(monkeypatch):
    monkeypatch.setattr(settings, "openai_enabled", False)
    monkeypatch.setattr(settings, "anthropic_enabled", False)
    monkeypatch.setattr(settings, "ollama_enabled", False)
    monkeypatch.setattr(settings, "cerebras_enabled", True)
    monkeypatch.setattr(settings, "brain_env", "development")
    monkeypatch.setattr(settings, "cerebras_api_key", "test-cerebras-key")
    monkeypatch.setattr(settings, "cerebras_vision_model", "")
    monkeypatch.setattr(settings, "cerebras_clauses_model", "")
    monkeypatch.setattr(settings, "cerebras_reasoning_effort", "")


def _no_type_arrays(node) -> bool:
    if isinstance(node, dict):
        if isinstance(node.get("type"), list):
            return False
        return all(_no_type_arrays(v) for v in node.values())
    if isinstance(node, list):
        return all(_no_type_arrays(v) for v in node)
    return True


# ─── Réglages ────────────────────────────────────────────────────────────────

def test_coupe_par_defaut():
    from config import Settings

    s = Settings()
    assert s.cerebras_enabled is False
    assert s.cerebras_api_key == ""
    assert s.cerebras_model == "qwen-3.8-27b"
    assert s.cerebras_base_url == "https://api.cerebras.ai/v1"


def test_allume_seulement_avec_la_cle(monkeypatch):
    assert cerebras_client.enabled()
    monkeypatch.setattr(settings, "cerebras_api_key", "")
    assert not cerebras_client.enabled()


def test_client_pointe_vers_cerebras_et_reessaie():
    c = cerebras_client._client(30.0)
    assert "api.cerebras.ai" in str(c.base_url)
    assert c.max_retries == 3


def test_ordre_des_moteurs(monkeypatch):
    monkeypatch.setattr(settings, "anthropic_enabled", True)
    monkeypatch.setattr(settings, "anthropic_api_key", "k")
    assert providers.engines_enabled() == ["anthropic", "cerebras"]
    assert gateway.engines() == ["anthropic", "cerebras"]


# ─── Schéma ──────────────────────────────────────────────────────────────────

def test_schema_nullable_reecrit_en_anyof():
    out = cerebras_client.to_cerebras_schema(extract.EXTRACTION_SCHEMA)
    assert out["properties"]["budget_min"] == {"anyOf": [{"type": "number"}, {"type": "null"}]}
    assert _no_type_arrays(out)
    assert extract.EXTRACTION_SCHEMA["properties"]["budget_min"] == {"type": ["number", "null"]}  # original intact


def test_schema_photo_compatible():
    out = cerebras_client.to_cerebras_schema(PHOTO_ANALYSIS_JSON_SCHEMA)
    assert _no_type_arrays(out)
    assert len(json.dumps(out)) < 5000  # limite de Cerebras (hors descriptions)


# ─── Requête ─────────────────────────────────────────────────────────────────

SCHEMA = {"type": "object", "properties": {"a": {"type": "integer"}}, "required": ["a"], "additionalProperties": False}


def test_requete_json_stricte(monkeypatch):
    comp = FakeCompletions('{"a": 2}')
    fake_client(monkeypatch, comp)
    out = asyncio.run(cerebras_client.json_completion("bonjour", SCHEMA, "essai", system="consigne"))
    assert out == {"a": 2}
    call = comp.calls[0]
    assert call["model"] == "qwen-3.8-27b"
    assert call["messages"] == [{"role": "system", "content": "consigne"}, {"role": "user", "content": "bonjour"}]
    assert call["response_format"] == {"type": "json_schema", "json_schema": {"name": "essai", "strict": True, "schema": SCHEMA}}
    assert "max_completion_tokens" in call
    assert not {"temperature", "top_p", "extra_body"} & set(call)


def test_effort_de_reflexion_transmis(monkeypatch):
    monkeypatch.setattr(settings, "cerebras_reasoning_effort", "none")
    comp = FakeCompletions('{"a": 1}')
    fake_client(monkeypatch, comp)
    asyncio.run(cerebras_client.json_completion("x", SCHEMA, "essai"))
    assert comp.calls[0]["extra_body"] == {"reasoning_effort": "none"}


def test_reponse_coupee_est_une_erreur(monkeypatch):
    fake_client(monkeypatch, FakeCompletions('{"a": 1}', finish_reason="length"))
    with pytest.raises(cerebras_client.CerebrasError):
        asyncio.run(cerebras_client.json_completion("x", SCHEMA, "essai"))


def test_image_seulement_en_base64():
    assert cerebras_client.image_part(None, "QUJD", "image/png") == {
        "type": "image_url", "image_url": {"url": "data:image/png;base64,QUJD"}}
    with pytest.raises(cerebras_client.CerebrasError):
        cerebras_client.image_part("https://x.test/a.jpg", None, "image/jpeg")


# ─── Branchement dans les modules ────────────────────────────────────────────

def test_vision_avec_cerebras(monkeypatch):
    comp = FakeCompletions(json.dumps({"is_property_photo": True, "room_type": "salon"}))
    fake_client(monkeypatch, comp)
    analysis, engine = asyncio.run(providers.analyze_photo(None, "QUJD", "image/jpeg", None))
    assert engine == "cerebras" and analysis.room_type == "salon"
    call = comp.calls[0]
    assert call["model"] == "qwen-3.8-27b"
    content = call["messages"][0]["content"]
    assert content[1]["image_url"]["url"].startswith("data:image/jpeg;base64,")


def test_vision_modele_dedie(monkeypatch):
    monkeypatch.setattr(settings, "cerebras_vision_model", "inkling-2-small")
    comp = FakeCompletions(json.dumps({"is_property_photo": True, "room_type": "cuisine"}))
    fake_client(monkeypatch, comp)
    asyncio.run(providers.analyze_photo(None, "QUJD", "image/jpeg", None))
    assert comp.calls[0]["model"] == "inkling-2-small"


def test_vision_par_adresse_refusee(monkeypatch):
    fake_client(monkeypatch, FakeCompletions("{}"))
    with pytest.raises(providers.VisionUnavailable):
        asyncio.run(providers.analyze_photo("https://x.test/a.jpg", None, "image/jpeg", None))


def test_clauses_avec_cerebras_et_modele_dedie(monkeypatch):
    monkeypatch.setattr(settings, "cerebras_clauses_model", "gpt-oss-120b")
    comp = FakeCompletions('{"clauses": ["Le vendeur laisse la cuisine équipée."]}')
    fake_client(monkeypatch, comp)
    r = TestClient(app).post("/api/document/draft-clauses", headers=HEADERS, json={"points": "- cuisine laissée"})
    assert r.status_code == 200
    assert r.json()["engine"] == "cerebras"
    assert comp.calls[0]["model"] == "gpt-oss-120b"
    assert comp.calls[0]["messages"][0] == {"role": "system", "content": clauses.SYSTEM}


def test_criteres_et_message_avec_cerebras(monkeypatch):
    fake_client(monkeypatch, FakeCompletions('{"message": " Bonjour Salma "}'))
    assert asyncio.run(pitch._call_llm("consigne")) == ("Bonjour Salma", "cerebras")
    fake_client(monkeypatch, FakeCompletions('{"ok": true}'))
    assert asyncio.run(extract._call_llm("texte")) == ({"ok": True}, "cerebras")


def test_sante_indique_le_moteur():
    assert TestClient(app).get("/health").json()["llm"]["cerebras"] is True
