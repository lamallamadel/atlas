"""Corrections de la revue finale (SF-29) : contrôle fidèle à l'usage réel, adresses, accès au brain."""

import asyncio
import json
import socket
from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

from llm import claude as claude_client
from llm import check as llm_check
from llm import override as llm_override
from config import settings
from document import clauses
from llm.override import LlmOverrideError, Override
from main import app

KEY = {"X-API-Key": settings.api_key, "X-LLM-Allowed": "1"}
CLAUDE = {**KEY, "X-LLM-Provider": "anthropic", "X-LLM-Model": "m", "X-LLM-Api-Key": "sk-agence"}
COMPAT = {
    **KEY,
    "X-LLM-Provider": "openai_compatible",
    "X-LLM-Model": "m",
    "X-LLM-Base-Url": "https://llm.example.com/v1",
    "X-LLM-Api-Key": "sk-agence",
}
TURN = {"messages": [{"role": "user", "text": "Bonjour"}]}


class StatusError(Exception):
    def __init__(self, status_code, message, code=None):
        super().__init__(message)
        self.status_code = status_code
        self.code = code


NO_EFFORT = StatusError(400, "This model does not support the effort parameter.")
NO_TEMPERATURE = StatusError(400, "Unsupported value: 'temperature' does not support 0.1", "unsupported_value")
TOO_SHORT = StatusError(400, "Could not finish the message because max_tokens or model output limit was reached.")


@pytest.fixture
def claude(monkeypatch):
    state = SimpleNamespace(calls=[], error=None)

    async def create(**kw):
        state.calls.append(kw)
        if state.error:
            raise state.error
        return SimpleNamespace(
            stop_reason="end_turn", content=[SimpleNamespace(type="text", text='{"ok": true}')]
        )

    monkeypatch.setattr(
        claude_client, "_client", lambda timeout: SimpleNamespace(messages=SimpleNamespace(create=create))
    )
    return state


@pytest.fixture
def openai(monkeypatch):
    state = SimpleNamespace(calls=[], content='{"clauses": ["Une clause."]}')

    async def create(**kw):
        state.calls.append(kw)
        message = SimpleNamespace(content=state.content, tool_calls=None)
        return SimpleNamespace(choices=[SimpleNamespace(message=message)])

    fake = SimpleNamespace(chat=SimpleNamespace(completions=SimpleNamespace(create=create)))
    monkeypatch.setattr(llm_override, "openai_client", lambda timeout=None, max_retries=None: fake)
    return state


def _dns(monkeypatch, result):
    def lookup(host, port, *a, **k):
        if isinstance(result, Exception):
            raise result
        return [(2, 1, 6, "", (result, 443))]

    monkeypatch.setattr(socket, "getaddrinfo", lookup)


def test_check_tries_json_and_tools_like_production(claude):
    assert TestClient(app).post("/api/llm/check", headers=CLAUDE).status_code == 200
    assert any("format" in c.get("output_config", {}) for c in claude.calls)
    assert any(c.get("tools") for c in claude.calls)
    assert min(c["max_tokens"] for c in claude.calls) >= 1000


def test_check_openai_tries_json_and_tools(openai):
    headers = {**CLAUDE, "X-LLM-Provider": "openai"}
    openai.content = '{"ok": true}'
    assert TestClient(app).post("/api/llm/check", headers=headers).status_code == 200
    assert any(c.get("response_format") for c in openai.calls)
    assert any(c.get("tools") for c in openai.calls)
    assert min(c["max_completion_tokens"] for c in openai.calls) >= 1000


def test_optional_parameters_are_left_out_for_a_chosen_model(claude, openai):
    token = llm_override.set_current(Override("anthropic", "m", None, "k"))
    try:
        asyncio.run(claude_client.json_completion("x", {"type": "object"}))
    finally:
        llm_override.reset(token)
    assert "effort" not in claude.calls[0]["output_config"]

    token = llm_override.set_current(Override("openai", "m", None, "k"))
    try:
        asyncio.run(clauses.draft(clauses.ClausesRequest(points="Remise des clés le 1er mars")))
    finally:
        llm_override.reset(token)
    assert "temperature" not in openai.calls[0]


def test_server_model_keeps_its_parameters(claude, openai, monkeypatch):
    asyncio.run(claude_client.json_completion("x", {"type": "object"}))
    assert claude.calls[0]["output_config"]["effort"] == settings.anthropic_effort
    monkeypatch.setattr(settings, "openai_enabled", True)
    monkeypatch.setattr(settings, "openai_api_key", "k")
    asyncio.run(clauses.draft(clauses.ClausesRequest(points="Remise des clés le 1er mars")))
    assert openai.calls[0]["temperature"] == 0.1


@pytest.mark.parametrize("exc", [NO_EFFORT, NO_TEMPERATURE])
def test_unsuitable_model_is_reported(claude, exc):
    claude.error = exc
    r = TestClient(app).post("/api/assistant/turn", headers=CLAUDE, json=TURN)
    assert r.headers["x-llm-failure"] == "LLM_MODEL_UNSUITABLE"


@pytest.mark.parametrize(
    "exc", [StatusError(400, "prompt is too long: 250000 tokens"), StatusError(400, "image format not supported")]
)
def test_a_single_bad_request_does_not_alert(claude, exc):
    claude.error = exc
    r = TestClient(app).post("/api/assistant/turn", headers=CLAUDE, json=TURN)
    assert "x-llm-failure" not in r.headers


def test_a_400_naming_the_model_is_not_an_unknown_model():
    assert llm_check.classify(TOO_SHORT)[0] == "LLM_MODEL_UNSUITABLE"
    assert llm_check.classify(StatusError(400, "x", "model_not_found"))[0] == "LLM_MODEL_REFUSED"
    assert llm_check.classify(StatusError(400, "The model `x` does not exist"))[0] == "LLM_MODEL_REFUSED"


def test_dns_outage_is_an_outage_not_a_refusal(monkeypatch):
    _dns(monkeypatch, socket.gaierror("temporaire"))
    r = TestClient(app).post("/api/vision/analyze", headers=COMPAT, json={"image_b64": "aGk="})
    assert r.status_code == 503
    assert "x-llm-failure" not in r.headers


def test_address_become_private_is_an_outage_and_is_reported(monkeypatch):
    _dns(monkeypatch, "10.0.0.5")
    r = TestClient(app).post("/api/vision/analyze", headers=COMPAT, json={"image_b64": "aGk="})
    assert r.status_code == 503
    assert r.headers["x-llm-failure"] == "LLM_BASE_URL_REFUSED"


def test_check_still_refuses_a_private_address(monkeypatch):
    _dns(monkeypatch, "10.0.0.5")
    r = TestClient(app).post("/api/llm/check", headers=COMPAT)
    assert (r.status_code, r.json()["code"]) == (400, "LLM_BASE_URL_REFUSED")


@pytest.mark.parametrize("key", [None, "mauvaise", "clé"])
def test_selection_is_ignored_without_the_brain_key(monkeypatch, key):
    looked_up = []
    monkeypatch.setattr(socket, "getaddrinfo", lambda host, *a, **k: looked_up.append(host) or [])
    headers = {k: v for k, v in COMPAT.items() if k != "X-API-Key"}
    if key:
        headers["X-API-Key"] = key.encode("utf-8")
    assert TestClient(app).get("/health", headers=headers).status_code == 200
    assert "llm.example.com" not in looked_up


@pytest.mark.parametrize("ip", ["100.64.0.1", "::ffff:10.0.0.1", "192.168.1.1", "::1"])
def test_non_public_addresses_are_refused(monkeypatch, ip):
    _dns(monkeypatch, ip)
    with pytest.raises(LlmOverrideError):
        llm_override.validate_base_url("https://llm.example.com/v1")


def test_provider_text_of_a_lasting_failure_is_not_kept():
    token = llm_override.set_current(Override("openai", "m", None, "sk-agence-123"))
    try:
        text = llm_override.note_failure(StatusError(401, "Incorrect API key provided: sk-ag***123"))
    finally:
        llm_override.reset(token)
    assert text == "LLM_KEY_REFUSED"


def test_check_refuses_a_service_that_ignores_the_json_schema(openai):
    openai.content = "Bien sûr, voici la réponse."
    r = TestClient(app).post("/api/llm/check", headers={**CLAUDE, "X-LLM-Provider": "openai"})
    assert (r.status_code, r.json()["code"]) == (422, "LLM_MODEL_UNSUITABLE")
