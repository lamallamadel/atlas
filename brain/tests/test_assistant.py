import json
from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

from assistant import turn
from llm import claude as claude_client
from main import app, settings

client = TestClient(app)
HEADERS = {"X-API-Key": settings.api_key, "X-LLM-Allowed": "1"}
TOOLS = [{"name": "chercher_dossiers", "description": "Chercher des dossiers",
          "input_schema": {"type": "object", "properties": {"texte": {"type": "string"}}}}]


@pytest.fixture(autouse=True)
def no_engines(monkeypatch):
    for k in ("openai_enabled", "ollama_enabled", "cerebras_enabled", "anthropic_enabled"):
        monkeypatch.setattr(settings, k, False)


def body(**kw):
    return {"messages": [{"role": "user", "text": "Quels dossiers relancer ?"}], "tools": TOOLS, **kw}


def test_sans_moteur_503_et_aucune_reponse_inventee():
    assert client.get("/api/assistant/capabilities", headers=HEADERS).json() == {"assistant": False, "engine": None}
    r = client.post("/api/assistant/turn", headers=HEADERS, json=body())
    assert r.status_code == 503 and r.json()["detail"] == "LLM_UNAVAILABLE"


def test_clef_obligatoire():
    assert client.post("/api/assistant/turn", json=body()).status_code in (401, 403)


class FakeAnthropic:
    def __init__(self, content, stop="end_turn"):
        self.seen = {}
        self.content, self.stop = content, stop
        self.messages = self

    async def create(self, **kw):
        self.seen.update(kw)
        return SimpleNamespace(stop_reason=self.stop, content=self.content)


def anthropic_on(monkeypatch, fake):
    monkeypatch.setattr(settings, "anthropic_enabled", True)
    monkeypatch.setattr(settings, "anthropic_api_key", "k")
    monkeypatch.setattr(claude_client, "_client", lambda timeout: fake)


def test_claude_demande_un_outil(monkeypatch):
    fake = FakeAnthropic([SimpleNamespace(type="tool_use", id="t1", name="chercher_dossiers", input={"texte": "Alami"})], "tool_use")
    anthropic_on(monkeypatch, fake)
    r = client.post("/api/assistant/turn", headers=HEADERS, json=body(context="Utilisateur : Adel"))
    assert r.status_code == 200
    assert r.json() == {"text": None, "tool_calls": [{"id": "t1", "name": "chercher_dossiers", "input": {"texte": "Alami"}}], "engine": "anthropic"}
    assert "N'invente jamais" in fake.seen["system"] and "Utilisateur : Adel" in fake.seen["system"]
    assert fake.seen["tools"][0]["name"] == "chercher_dossiers"


def test_les_resultats_d_outils_d_un_tour_vont_dans_un_message():
    msgs = [turn.Message(role="user", text="Relances ?"),
            turn.Message(role="assistant", tool_calls=[turn.ToolCall(id="a", name="x"), turn.ToolCall(id="b", name="y")]),
            turn.Message(role="tool", tool_call_id="a", content="{}"),
            turn.Message(role="tool", tool_call_id="b", content="[]")]
    out = turn.to_anthropic(msgs)
    assert [m["role"] for m in out] == ["user", "assistant", "user"]
    assert [b["tool_use_id"] for b in out[2]["content"]] == ["a", "b"]


def test_un_outil_non_permis_est_refuse(monkeypatch):
    anthropic_on(monkeypatch, FakeAnthropic([SimpleNamespace(type="tool_use", id="t", name="supprimer_tout", input={})], "tool_use"))
    assert client.post("/api/assistant/turn", headers=HEADERS, json=body()).status_code == 503


def test_reponse_finale(monkeypatch):
    anthropic_on(monkeypatch, FakeAnthropic([SimpleNamespace(type="text", text=" Aucun dossier à relancer. ")]))
    r = client.post("/api/assistant/turn", headers=HEADERS, json=body())
    assert r.json()["text"] == "Aucun dossier à relancer." and r.json()["tool_calls"] == []


def test_panne_du_moteur_donne_503(monkeypatch):
    class Broken(FakeAnthropic):
        async def create(self, **kw):
            raise TimeoutError("trop long")
    anthropic_on(monkeypatch, Broken([]))
    assert client.post("/api/assistant/turn", headers=HEADERS, json=body()).status_code == 503


def test_format_openai_pour_cerebras():
    msgs = [turn.Message(role="user", text="Relances ?"),
            turn.Message(role="assistant", tool_calls=[turn.ToolCall(id="a", name="x", input={"n": 1})]),
            turn.Message(role="tool", tool_call_id="a", content="{}")]
    out = turn.to_openai("S", msgs)
    assert out[0] == {"role": "system", "content": "S"}
    assert json.loads(out[2]["tool_calls"][0]["function"]["arguments"]) == {"n": 1}
    assert out[3] == {"role": "tool", "tool_call_id": "a", "content": "{}"}


def test_la_consigne_interdit_d_annoncer_une_action_faite():
    from assistant.turn import SYSTEM

    assert "proposer_" in SYSTEM
    assert "Ne dis jamais que c'est envoyé" in SYSTEM
