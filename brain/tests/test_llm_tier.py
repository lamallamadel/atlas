"""Niveau d'intelligence par niveau d'agence (grille du 2026-12-29) : en-tête X-LLM-Tier.

IA rapide (Claude Haiku) par défaut ; IA avancée (Claude Sonnet) quand le serveur Atlas la demande ;
effort plus poussé pour le niveau Réseau. Aucun appel réseau.
"""

from llm import claude as claude_client
from llm import override
from config import settings


def _with_tier(value: str):
    return override.set_tier(value)


def test_fast_by_default():
    assert override.tier() == "FAST"
    assert claude_client.model_name() == settings.anthropic_model
    assert claude_client.effort() == settings.anthropic_effort


def test_unknown_tier_is_fast():
    token = _with_tier("TURBO")
    try:
        assert override.tier() == "FAST"
    finally:
        override._tier.reset(token)


def test_advanced_tier_uses_advanced_model():
    token = _with_tier("ADVANCED")
    try:
        assert claude_client.model_name() == settings.anthropic_advanced_model
        assert claude_client.effort() == settings.anthropic_effort
    finally:
        override._tier.reset(token)


def test_deep_tier_raises_effort():
    token = _with_tier("ADVANCED_DEEP")
    try:
        assert claude_client.model_name() == settings.anthropic_advanced_model
        assert claude_client.effort() == settings.anthropic_deep_effort
    finally:
        override._tier.reset(token)


def test_advanced_tier_does_not_change_another_provider():
    token = _with_tier("ADVANCED")
    ov = override.set_current(override.Override(provider="openai", model="gpt-x", api_key="k"))
    try:
        # Claude n'est pas le moteur choisi : son nom de modèle reste celui du serveur.
        assert claude_client.model_name() == settings.anthropic_model
    finally:
        override.reset(ov)
        override._tier.reset(token)


def test_platform_anthropic_selection_gets_advanced_model():
    token = _with_tier("ADVANCED")
    ov = override.set_current(override.Override(provider="anthropic", model="claude-haiku-5-5", api_key="k"))
    try:
        assert claude_client.model_name() == settings.anthropic_advanced_model
    finally:
        override.reset(ov)
        override._tier.reset(token)
