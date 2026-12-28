"""POST /api/llm/check : test d'un fournisseur avant enregistrement (SF-29, lot 5).

Aucun appel réseau : le client Anthropic et le client OpenAI sont remplacés.
"""

from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

from llm import claude as claude_client
from llm import override as llm_override
from config import settings
from main import app

HEADERS = {"X-API-Key": settings.api_key, "X-LLM-Allowed": "1"}
SECRET = "sk-ant-SECRET-VALUE-987654"


class StatusError(Exception):
    def __init__(self, status_code: int, message: str):
        super().__init__(message)
        self.status_code = status_code


class FakeMessages:
    def __init__(self, error: Exception | None = None):
        self.error = error
        self.calls: list[dict] = []

    async def create(self, **kwargs):
        self.calls.append(kwargs)
        if self.error is not None:
            raise self.error
        return SimpleNamespace(stop_reason="end_turn", content=[SimpleNamespace(type="text", text='{"ok": true}')])


def _anthropic_with(monkeypatch, messages: FakeMessages) -> None:
    monkeypatch.setattr(claude_client, "_client", lambda timeout: SimpleNamespace(messages=messages))


def _check(provider_headers: dict) -> tuple[int, dict]:
    with TestClient(app) as client:
        r = client.post("/api/llm/check", headers={**HEADERS, **provider_headers})
    return r.status_code, r.json()


def _anthropic_headers(key: str = SECRET) -> dict:
    return {"X-LLM-Provider": "anthropic", "X-LLM-Model": "claude-test", "X-LLM-Api-Key": key}


def test_check_ok_with_mocked_engine(monkeypatch):
    messages = FakeMessages()
    _anthropic_with(monkeypatch, messages)
    status, body = _check(_anthropic_headers())
    assert status == 200
    assert body == {"ok": True, "model": "claude-test"}
    assert messages.calls and messages.calls[0]["model"] == "claude-test"


def test_check_bad_key_maps_to_key_refused(monkeypatch):
    _anthropic_with(monkeypatch, FakeMessages(StatusError(401, "invalid x-api-key")))
    status, body = _check(_anthropic_headers())
    assert status == 422
    assert body["code"] == "LLM_KEY_REFUSED"


def test_check_unknown_model_maps_to_model_refused(monkeypatch):
    _anthropic_with(monkeypatch, FakeMessages(StatusError(404, "model: not_found")))
    status, body = _check(_anthropic_headers())
    assert status == 422
    assert body["code"] == "LLM_MODEL_REFUSED"


def test_check_message_never_contains_key(monkeypatch):
    # Le fournisseur renvoie la clé dans son message d'erreur : elle doit être masquée.
    _anthropic_with(monkeypatch, FakeMessages(StatusError(500, f"echo {SECRET}")))
    status, body = _check(_anthropic_headers())
    assert status == 422
    assert body["code"] == "LLM_UNAVAILABLE"
    assert SECRET not in str(body)


def test_check_without_selection_is_refused():
    status, body = _check({})
    assert status == 422
    assert body["code"] == "LLM_NOT_SELECTED"


def test_check_openai_compatible_uses_its_model(monkeypatch):
    calls = []

    class FakeCompletions:
        async def create(self, **kwargs):
            calls.append(kwargs)
            return SimpleNamespace(choices=[SimpleNamespace(message=SimpleNamespace(content='{"ok": true}'))])

    fake = SimpleNamespace(chat=SimpleNamespace(completions=FakeCompletions()))
    monkeypatch.setattr(llm_override, "openai_client", lambda timeout=None, max_retries=None: fake)
    monkeypatch.setattr(
        "socket.getaddrinfo",
        lambda host, port, *a, **k: [(2, 1, 6, "", ("93.184.216.34", 443))],
    )
    status, body = _check(
        {
            "X-LLM-Provider": "openai_compatible",
            "X-LLM-Model": "llm-small",
            "X-LLM-Base-Url": "https://llm.example.com/v1",
            "X-LLM-Api-Key": "sk-compat",
        }
    )
    assert status == 200
    assert body == {"ok": True, "model": "llm-small"}
    assert calls[0]["model"] == "llm-small"


def _connection_error(name, cause):
    """Même forme que les SDK : une erreur de connexion qui garde sa cause."""
    base = type("APIConnectionError", (Exception,), {})
    exc = (base if name == "APIConnectionError" else type(name, (base,), {}))("Connection error.")
    exc.__cause__ = cause
    return exc


def test_check_tells_a_network_failure_from_a_provider_outage(monkeypatch, caplog):
    failure = _connection_error("APIConnectionError", OSError(-2, f"Name or service not known {SECRET}"))
    _anthropic_with(monkeypatch, FakeMessages(failure))
    status, body = _check(_anthropic_headers())
    assert (status, body["code"]) == (422, "LLM_UNREACHABLE")
    assert "OSError" in caplog.text and SECRET not in caplog.text


def test_check_timeout_stays_a_provider_outage(monkeypatch):
    _anthropic_with(monkeypatch, FakeMessages(_connection_error("APITimeoutError", None)))
    status, body = _check(_anthropic_headers())
    assert (status, body["code"]) == (422, "LLM_UNAVAILABLE")


def test_check_connection_never_made_is_a_network_failure(monkeypatch):
    cause = type("ConnectTimeout", (Exception,), {})()
    _anthropic_with(monkeypatch, FakeMessages(_connection_error("APITimeoutError", cause)))
    status, body = _check(_anthropic_headers())
    assert (status, body["code"]) == (422, "LLM_UNREACHABLE")
