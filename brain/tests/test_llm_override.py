"""Sélection du fournisseur par requête (SF-29, lot 5) : un seul moteur, pas de repli, pas de fuite.

Aucun appel réseau : les clients sont remplacés, les adresses DNS sont fixées.
"""

import asyncio
import logging
import socket

import pytest
from fastapi.testclient import TestClient

from llm import claude as claude_client
from llm import override as llm_override
from assistant import turn
from config import settings
from document import clauses
from llm import gateway
from llm.override import LlmOverrideError, LlmOverrideMiddleware, Override
from main import app

HEADERS = {"X-API-Key": settings.api_key, "X-LLM-Allowed": "1"}
SECRET = "sk-SECRET-VALUE-123456"


@pytest.fixture
def server_openai(monkeypatch):
    """Le serveur a OpenAI activé : il ne doit servir que si aucune sélection n'est donnée."""
    monkeypatch.setattr(settings, "openai_enabled", True)
    monkeypatch.setattr(settings, "openai_api_key", "sk-server")


@pytest.fixture
def public_dns(monkeypatch):
    def fake_getaddrinfo(host, port, *args, **kwargs):
        return [(socket.AF_INET, socket.SOCK_STREAM, 6, "", ("93.184.216.34", port or 443))]

    monkeypatch.setattr(socket, "getaddrinfo", fake_getaddrinfo)


def _use(override: Override):
    return llm_override.set_current(override)


def test_override_selects_only_that_engine(server_openai):
    token = _use(Override("anthropic", model="claude-test", api_key="sk-a"))
    try:
        assert turn.engine() == "anthropic"
        assert clauses.engine() == "anthropic"
    finally:
        llm_override.reset(token)


def test_no_override_keeps_server_engines(server_openai, monkeypatch):
    monkeypatch.setattr(claude_client, "enabled", lambda: False)
    assert llm_override.current() is None
    assert turn.engine() == "openai"


def test_override_no_fallback_when_engine_fails(server_openai, monkeypatch):
    called = {"openai": 0}

    async def failing_claude(*args, **kwargs):
        raise RuntimeError("quota")

    async def spy_openai(ask):
        called["openai"] += 1
        return {"clauses": ["x"]}

    monkeypatch.setattr(claude_client, "json_completion", failing_claude)
    monkeypatch.setitem(gateway.JSON_ENGINES, "openai", spy_openai)
    token = _use(Override("anthropic", api_key="sk-a"))
    try:
        with pytest.raises(gateway.LlmUnavailable):
            asyncio.run(clauses.draft(clauses.ClausesRequest(points="Vente 1 000 000 MAD")))
    finally:
        llm_override.reset(token)
    assert called["openai"] == 0


def test_validate_refuses_http_and_internal_addresses():
    for url in ["http://api.example.com", "https://localhost", "https://10.0.0.5", "https://169.254.169.254"]:
        with pytest.raises(LlmOverrideError) as exc:
            llm_override.validate_base_url(url)
        assert exc.value.code == "LLM_BASE_URL_REFUSED", url


def test_validate_refuses_name_resolving_to_private_address(monkeypatch):
    monkeypatch.setattr(
        socket,
        "getaddrinfo",
        lambda host, port, *a, **k: [(socket.AF_INET, socket.SOCK_STREAM, 6, "", ("10.1.2.3", 443))],
    )
    with pytest.raises(LlmOverrideError) as exc:
        llm_override.validate_base_url("https://llm.example.test/v1")
    assert exc.value.code == "LLM_BASE_URL_REFUSED"


def test_compatible_provider_uses_its_base_url(public_dns):
    token = _use(Override("openai_compatible", model="m", base_url="https://llm.example.com/v1", api_key="sk-c"))
    try:
        client = llm_override.openai_client(timeout=5)
        assert str(client.base_url).startswith("https://llm.example.com/v1")
        assert llm_override.openai_model("gpt-4o-mini") == "m"
    finally:
        llm_override.reset(token)


def test_unknown_provider_header_is_refused():
    with pytest.raises(LlmOverrideError) as exc:
        llm_override.from_headers({"x-llm-provider": "gemini", "x-llm-api-key": "k"})
    assert exc.value.code == "LLM_PROVIDER_UNKNOWN"


def test_key_is_not_in_repr():
    assert SECRET not in repr(Override("anthropic", api_key=SECRET))


def test_middleware_sets_then_clears_selection():
    seen = {}

    async def inner(scope, receive, send):
        seen["during"] = llm_override.current()
        await send({"type": "http.response.start", "status": 200, "headers": []})
        await send({"type": "http.response.body", "body": b""})

    async def run():
        scope = {
            "type": "http",
            "headers": [(b"x-api-key", settings.api_key.encode()), (b"x-llm-provider", b"anthropic"), (b"x-llm-api-key", SECRET.encode())],
        }

        async def receive():
            return {"type": "http.request"}

        async def send(message):
            pass

        await LlmOverrideMiddleware(inner)(scope, receive, send)

    asyncio.run(run())
    assert seen["during"] is not None and seen["during"].provider == "anthropic"
    assert llm_override.current() is None


def test_headers_never_logged(caplog):
    caplog.set_level(logging.DEBUG)
    with TestClient(app) as client:
        response = client.get(
            "/health", headers={**HEADERS, "X-LLM-Provider": "anthropic", "X-LLM-Api-Key": SECRET}
        )
    assert response.status_code == 200
    assert SECRET not in caplog.text
    assert SECRET not in response.text


def test_middleware_answers_400_for_unknown_provider():
    with TestClient(app) as client:
        response = client.get("/health", headers={**HEADERS, "X-LLM-Provider": "gemini", "X-LLM-Api-Key": "k"})
    assert response.status_code == 400
    assert response.json()["code"] == "LLM_PROVIDER_UNKNOWN"
