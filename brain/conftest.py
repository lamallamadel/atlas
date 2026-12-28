"""Configuration pytest commune au brain.

Lancer depuis le dossier brain/ :  python -m pytest
"""

import os
import sys

# API_KEY est obligatoire au démarrage : on fournit une clé de test
# avant que config.py ne soit importé.
os.environ.setdefault("API_KEY", "test-key")

sys.path.insert(0, os.path.dirname(__file__))

import pytest  # noqa: E402 (après la clé de test)


@pytest.fixture(autouse=True)
def llm_allowed():
    """Les appels directs aux fonctions jouent une agence qui a allumé l'IA ; par HTTP, c'est
    l'en-tête ``X-LLM-Allowed`` qui le dit (le refus par défaut est testé dans test_gateway)."""
    from llm import override  # noqa: PLC0415

    token = override.set_allowed(True)
    yield
    override._allowed.reset(token)
