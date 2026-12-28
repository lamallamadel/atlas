"""Clé d'agence en échec (SF-29, EX-IAF-004) : le brain le signale au serveur, sans repli ni fuite."""

import asyncio
import logging
from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

from llm import claude as claude_client
from llm import override as llm_override
from assistant import complete
from config import settings
from llm.override import Override
from main import app
from vision import providers

SECRET = "sk-SECRET-VALUE-123456"
HEADERS = {
    "X-API-Key": settings.api_key,
    "X-LLM-Allowed": "1",
    "X-LLM-Provider": "anthropic",
    "X-LLM-Model": "claude-agence",
    "X-LLM-Api-Key": SECRET,
}
TURN = {"messages": [{"role": "user", "text": "Bonjour"}]}


class StatusError(Exception):
    def __init__(self, status_code, message, code=None):
        super().__init__(message)
        self.status_code = status_code
        self.code = code


def _failing(monkeypatch, exc):
    async def create(**_):
        raise exc

    fake = SimpleNamespace(messages=SimpleNamespace(create=create))
    monkeypatch.setattr(claude_client, "_client", lambda timeout: fake)


@pytest.mark.parametrize(
    "exc, code",
    [
        (StatusError(401, "bad key"), "LLM_KEY_REFUSED"),
        (StatusError(404, "model not found"), "LLM_MODEL_REFUSED"),
        (StatusError(400, "Your credit balance is too low"), "LLM_CREDIT_EXHAUSTED"),
        (StatusError(429, "quota", code="insufficient_quota"), "LLM_CREDIT_EXHAUSTED"),
    ],
)
def test_lasting_failure_is_reported(monkeypatch, exc, code):
    _failing(monkeypatch, exc)
    r = TestClient(app).post("/api/assistant/turn", headers=HEADERS, json=TURN)
    assert r.status_code == 503
    assert r.headers["x-llm-failure"] == code


@pytest.mark.parametrize("exc", [StatusError(529, "overloaded"), StatusError(429, "slow down"), TimeoutError()])
def test_passing_outage_is_not_reported(monkeypatch, exc):
    _failing(monkeypatch, exc)
    r = TestClient(app).post("/api/assistant/turn", headers=HEADERS, json=TURN)
    assert r.status_code == 503
    assert "x-llm-failure" not in r.headers


def test_reported_even_when_a_template_answers(monkeypatch):
    """La lecture des critères retombe sur les règles (200) : l'échec de la clé reste signalé."""
    _failing(monkeypatch, StatusError(401, "bad key"))
    r = TestClient(app).post(
        "/api/match/extraire-criteres",
        headers=HEADERS,
        json={"textes": [{"source": "note", "texte": "Cherche un appartement à Tanger"}]},
    )
    assert r.status_code == 200
    assert r.headers["x-llm-failure"] == "LLM_KEY_REFUSED"


def test_server_engine_failure_is_not_an_agency_failure(monkeypatch):
    monkeypatch.setattr(settings, "anthropic_enabled", True)
    monkeypatch.setattr(settings, "anthropic_api_key", "server")
    _failing(monkeypatch, StatusError(401, "bad key"))
    r = TestClient(app).post("/api/assistant/turn", headers={"X-API-Key": settings.api_key, "X-LLM-Allowed": "1"}, json=TURN)
    assert r.status_code == 503
    assert "x-llm-failure" not in r.headers


def test_key_echoed_by_the_provider_is_not_logged(monkeypatch, caplog):
    _failing(monkeypatch, StatusError(401, f"Incorrect API key: {SECRET}"))
    with caplog.at_level(logging.DEBUG):
        r = TestClient(app).post("/api/assistant/turn", headers=HEADERS, json=TURN)
    assert SECRET not in caplog.text
    assert SECRET not in r.text


def test_openai_client_does_not_follow_redirects():
    token = llm_override.set_current(Override("openai_compatible", "m", "https://llm.example.com/v1", "k"))
    try:
        assert llm_override.openai_client(timeout=5)._client.follow_redirects is False
    finally:
        llm_override.reset(token)


def test_photo_analysis_uses_the_agency_model(monkeypatch):
    seen = {}

    async def fake(content, schema, *, model=None, **_):
        seen["model"] = model or claude_client.model_name()
        raise RuntimeError("stop")

    monkeypatch.setattr(claude_client, "json_completion", fake)
    monkeypatch.setattr(settings, "anthropic_vision_model", "claude-serveur")
    token = llm_override.set_current(Override("anthropic", "claude-agence", None, SECRET))
    try:
        with pytest.raises(providers.VisionUnavailable):
            asyncio.run(providers.analyze_photo(None, "aGk=", "image/jpeg", None))
    finally:
        llm_override.reset(token)
    assert seen["model"] == "claude-agence"


def test_tab_suggestion_uses_the_agency_key(monkeypatch):
    seen = {}

    async def create(**kw):
        seen["model"] = kw["model"]
        return SimpleNamespace(choices=[SimpleNamespace(message=SimpleNamespace(content="à relancer ?"))])

    def client(timeout=None, max_retries=None):
        seen["key"] = llm_override.current().api_key
        return SimpleNamespace(chat=SimpleNamespace(completions=SimpleNamespace(create=create)))

    monkeypatch.setattr(llm_override, "openai_client", client)
    token = llm_override.set_current(Override("openai", "gpt-agence", None, SECRET))
    try:
        asyncio.run(complete.run(complete.CompleteRequest(text="Quels clients")))
    finally:
        llm_override.reset(token)
    assert seen == {"key": SECRET, "model": "gpt-agence"}
