"""Porte unique vers les modèles (SF-27, lot 1) : rien sans accord, aucun repli caché, tout est mesuré."""

import json
import pathlib
from types import SimpleNamespace

import openai
import pytest
from fastapi.testclient import TestClient

from config import settings
from llm import gateway, override
from llm.override import Override
from main import app

KEY = {"X-API-Key": settings.api_key}
ALLOWED = {**KEY, "X-LLM-Allowed": "1"}
EUROPE = {**ALLOWED, "X-LLM-Provider": "mistral", "X-LLM-Model": "mistral-agence", "X-LLM-Api-Key": "cle-eu"}
PDF = {"name": "bail.pdf", "media_type": "application/pdf", "data": "aGVsbG8="}

# Toutes les fonctions du brain qui savent appeler un modèle.
CALLS = {
    "assistant": ("/api/assistant/turn", {"messages": [{"role": "user", "text": "Bonjour"}]}),
    "suite": ("/api/assistant/complete", {"text": "Mes dossiers"}),
    "criteres": ("/api/match/extraire-criteres", {"textes": [{"source": "note", "texte": "Un appartement"}]}),
    "reponse": ("/api/match/reponse", {"message": "Hmm, avec ma femme", "recu_le": "2026-12-28T10:00:00"}),
    "message": ("/api/match/proposition", {"bien": {"ville": "Tanger"}}),
    "clauses": ("/api/document/draft-clauses", {"points": "cuisine laissée"}),
    "photo": ("/api/vision/analyze", {"image_base64": "aGVsbG8=", "content_type": "image/jpeg"}),
    "description": ("/api/vision/description", {"declared": {"city": "Tanger"}}),
}


@pytest.fixture
def provider(monkeypatch):
    """Faux fournisseur, compatible OpenAI : il compte les appels et les adresses."""
    state = SimpleNamespace(clients=[], calls=[], content="{}")

    async def create(**kw):
        state.calls.append(kw)
        message = SimpleNamespace(content=state.content, tool_calls=None)
        return SimpleNamespace(
            choices=[SimpleNamespace(finish_reason="stop", message=message)],
            usage=SimpleNamespace(prompt_tokens=11, completion_tokens=4),
        )

    def client(**kw):
        state.clients.append(kw)
        return SimpleNamespace(chat=SimpleNamespace(completions=SimpleNamespace(create=create)))

    monkeypatch.setattr(openai, "AsyncOpenAI", client)
    for name in ("anthropic_enabled", "cerebras_enabled", "ollama_enabled"):
        monkeypatch.setattr(settings, name, False)
    monkeypatch.setattr(settings, "openai_enabled", True)
    monkeypatch.setattr(settings, "openai_api_key", "sk-serveur")
    return state


def post(name, headers):
    url, body = CALLS[name]
    return TestClient(app).post(url, headers=headers, json=body)


@pytest.mark.parametrize("name", CALLS)
def test_sans_accord_aucun_appel_meme_avec_une_cle(provider, name):
    r = post(name, KEY)
    assert r.status_code != 404, r.text
    assert provider.calls == []
    # Un fournisseur donné sans l'accord ne suffit pas non plus.
    post(name, {k: v for k, v in EUROPE.items() if k != "X-LLM-Allowed"})
    assert provider.calls == []
    assert "x-llm-usage" not in r.headers


@pytest.mark.parametrize("name", CALLS)
def test_avec_accord_un_appel_et_il_est_mesure(provider, name):
    r = post(name, ALLOWED)
    assert len(provider.calls) == 1, r.text
    usage = json.loads(r.headers["x-llm-usage"])
    assert (usage["provider"], usage["in"], usage["out"], usage["calls"]) == ("openai", 11, 4, 1)
    assert usage["ms"] >= 0 and usage["model"]
    assert set(usage) == {"provider", "model", "in", "out", "ms", "calls", "ok"}


@pytest.mark.parametrize("name", CALLS)
def test_mistral_reste_en_europe(provider, name):
    post(name, EUROPE)
    assert len(provider.calls) == 1
    assert provider.clients[0]["base_url"] == "https://api.eu.mistral.ai/v1"
    assert provider.clients[0]["api_key"] == "cle-eu"
    call = provider.calls[0]
    assert call["model"] == "mistral-agence"
    assert "max_tokens" in call and "max_completion_tokens" not in call


def test_mistral_ne_lit_pas_les_pdf(provider):
    body = {"messages": [{"role": "user", "text": "Lis", "attachments": [PDF]}]}
    r = TestClient(app).post("/api/assistant/turn", headers=EUROPE, json=body)
    assert (r.status_code, r.json()["detail"]) == (422, "ATTACHMENT_UNSUPPORTED")
    assert provider.calls == []


def test_mistral_passe_le_controle_avant_enregistrement(provider):
    provider.content = '{"ok": true}'
    headers = {k: v for k, v in EUROPE.items() if k != "X-LLM-Allowed"}  # le contrôle précède l'accord
    r = TestClient(app).post("/api/llm/check", headers=headers)
    assert r.json() == {"ok": True, "model": "mistral-agence"}
    assert {c["base_url"] for c in provider.clients} == {"https://api.eu.mistral.ai/v1"}
    assert any("response_format" in c for c in provider.calls) and any(c.get("tools") for c in provider.calls)


def test_cerebras_du_serveur_refuse_hors_developpement(monkeypatch):
    monkeypatch.setattr(settings, "cerebras_enabled", True)
    monkeypatch.setattr(settings, "cerebras_api_key", "k")
    monkeypatch.setattr(settings, "openai_enabled", False)
    assert "cerebras" not in gateway.engines()
    monkeypatch.setattr(settings, "brain_env", "development")
    assert "cerebras" in gateway.engines()
    # Le choix d'une agence (SF-29) reste possible partout.
    monkeypatch.setattr(settings, "brain_env", "production")
    token = override.set_current(Override("cerebras", "m", None, "k"))
    try:
        assert gateway.engines() == ["cerebras"]
    finally:
        override.reset(token)


def test_l_accord_ne_vaut_que_pour_la_requete(provider):
    override.set_allowed(False)
    post("clauses", ALLOWED)
    assert not override.allowed()
    post("clauses", KEY)
    assert len(provider.calls) == 1


def test_l_accord_sans_la_cle_du_brain_ne_compte_pas(provider):
    r = TestClient(app).post(*[CALLS["clauses"][0]], headers={"X-LLM-Allowed": "1", "X-API-Key": "x"}, json=CALLS["clauses"][1])
    assert r.status_code == 403 and provider.calls == []


def test_aucun_module_n_appelle_un_modele_hors_de_la_porte():
    root = pathlib.Path(__file__).parent.parent
    offenders = []
    for path in root.rglob("*.py"):
        part = path.relative_to(root).parts
        if part[0] in ("llm", "tests", "scripts", "training"):
            continue
        source = path.read_text(encoding="utf-8")
        if any(word in source for word in ("chat.completions", "messages.create", "json_completion", "/api/chat", "/api/generate")):
            offenders.append(str(path))
    assert offenders == []
