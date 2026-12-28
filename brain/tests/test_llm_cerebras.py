"""Cerebras choisi par une agence ou la plateforme (SF-29) : sa clé, son modèle, jamais ceux du serveur."""

import asyncio
import json
from types import SimpleNamespace

import openai
import pytest
from fastapi.testclient import TestClient

from llm import cerebras as cerebras_client
from llm import override as llm_override
from assistant import complete, turn
from config import settings
from document import clauses
from llm.override import Override
from main import app
from match import extract, pitch
from vision import providers

HEADERS = {
    "X-API-Key": settings.api_key,
    "X-LLM-Allowed": "1",
    "X-LLM-Provider": "cerebras",
    "X-LLM-Model": "modele-agence",
    "X-LLM-Api-Key": "csk-agence",
}
PHOTO = {"name": "salon.jpg", "media_type": "image/jpeg", "data": "aGVsbG8="}
PDF = {"name": "bail.pdf", "media_type": "application/pdf", "data": "aGVsbG8="}


@pytest.fixture
def cerebras(monkeypatch):
    """Faux SDK : retient les réglages du client et chaque appel."""
    state = SimpleNamespace(clients=[], calls=[], content='{"ok": true}', finish="stop", error=None)
    # Le serveur a sa propre clé Cerebras, coupée : elle ne doit servir à rien ici.
    monkeypatch.setattr(settings, "cerebras_enabled", False)
    monkeypatch.setattr(settings, "cerebras_api_key", "csk-serveur")
    monkeypatch.setattr(settings, "cerebras_vision_model", "vision-serveur")
    monkeypatch.setattr(settings, "cerebras_clauses_model", "clauses-serveur")
    monkeypatch.setattr(settings, "cerebras_reasoning_effort", "high")

    async def create(**kw):
        state.calls.append(kw)
        if state.error:
            raise state.error
        message = SimpleNamespace(content=state.content, tool_calls=None)
        return SimpleNamespace(choices=[SimpleNamespace(finish_reason=state.finish, message=message)])

    def client(**kw):
        state.clients.append(kw)
        return SimpleNamespace(chat=SimpleNamespace(completions=SimpleNamespace(create=create)))

    monkeypatch.setattr(openai, "AsyncOpenAI", client)
    return state


@pytest.fixture
def chosen():
    token = llm_override.set_current(Override("cerebras", "modele-agence", None, "csk-agence"))
    yield
    llm_override.reset(token)


def _only_agency(state):
    assert state.calls and state.clients
    assert {c["api_key"] for c in state.clients} == {"csk-agence"}
    assert {c["base_url"] for c in state.clients} == {settings.cerebras_base_url}
    assert {c["model"] for c in state.calls} == {"modele-agence"}
    assert all("extra_body" not in c for c in state.calls)


def test_check_tries_json_and_tools(cerebras):
    r = TestClient(app).post("/api/llm/check", headers=HEADERS)
    assert (r.status_code, r.json()) == (200, {"ok": True, "model": "modele-agence"})
    _only_agency(cerebras)
    assert any("response_format" in c for c in cerebras.calls)
    assert any(c.get("tools") for c in cerebras.calls)
    assert {c["max_retries"] for c in cerebras.clients} == {0}


def test_check_refuses_a_model_that_cannot_answer(cerebras):
    cerebras.finish = "length"
    r = TestClient(app).post("/api/llm/check", headers=HEADERS)
    assert (r.status_code, r.json()["code"]) == (422, "LLM_MODEL_UNSUITABLE")


def test_check_never_repeats_the_key(cerebras):
    error = RuntimeError("Wrong API Key csk-agence")
    error.status_code = 401
    cerebras.error = error
    r = TestClient(app).post("/api/llm/check", headers=HEADERS)
    assert (r.status_code, r.json()["code"]) == (422, "LLM_KEY_REFUSED")
    assert "csk-agence" not in r.text


def test_every_text_uses_the_agency_key(cerebras, chosen):
    cerebras.content = json.dumps({"clauses": ["Une clause."], "description": "Un bien."})
    asyncio.run(clauses.draft(clauses.ClausesRequest(points="Les clés sont remises le 3.")))
    asyncio.run(providers.generate_description({"ville": "Tanger"}, "fr"))
    assert asyncio.run(extract._call_llm("texte"))[1] == "cerebras"
    asyncio.run(pitch._call_llm("texte"))
    assert len(cerebras.calls) == 4
    _only_agency(cerebras)


def test_photo_analysis_uses_the_agency_model(cerebras, chosen):
    with pytest.raises(providers.VisionUnavailable):  # la fausse réponse n'est pas une analyse
        asyncio.run(providers.analyze_photo(None, "aGVsbG8=", "image/jpeg", None))
    _only_agency(cerebras)


def test_assistant_and_suggestion_use_the_agency_key(cerebras, chosen):
    cerebras.content = "Bonjour"
    asyncio.run(turn.run(turn.TurnRequest(messages=[{"role": "user", "text": "Bonjour"}])))
    asyncio.run(complete.run(complete.CompleteRequest(text="Mes dossiers")))
    assert len(cerebras.calls) == 2
    _only_agency(cerebras)


def test_assistant_reads_photos_but_not_pdf(cerebras, chosen):
    cerebras.content = "Un salon."
    ask = lambda a: turn.TurnRequest(messages=[{"role": "user", "text": "Que vois-tu ?", "attachments": [a]}])  # noqa: E731
    asyncio.run(turn.run(ask(PHOTO)))
    assert cerebras.calls[0]["messages"][1]["content"][0]["image_url"]["url"].startswith("data:image/jpeg;base64,")
    with pytest.raises(turn.AttachmentUnsupported):
        asyncio.run(turn.run(ask(PDF)))
    assert len(cerebras.calls) == 1


def test_server_settings_without_a_choice(cerebras, monkeypatch):
    monkeypatch.setattr(settings, "cerebras_enabled", True)
    asyncio.run(cerebras_client.json_completion("texte", {"type": "object"}, "essai", model="autre"))
    assert cerebras.clients[0]["api_key"] == "csk-serveur"
    assert cerebras.calls[0]["model"] == "autre"
    assert cerebras.calls[0]["extra_body"] == {"reasoning_effort": "high"}
