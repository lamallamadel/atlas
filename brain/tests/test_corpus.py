"""Corpus fictif des messages de clients : une règle modifiée ne doit pas en faire reculer une autre."""

import pytest

from match.extract import rules_extract
from tests.corpus.evaluer import CORPUS, score

# Notes atteintes le 2026-12-28 par les règles seules. Les baisser demande une raison écrite.
MINIMUM = {"fr": 0.98, "darija_latine": 0.97, "darija_arabe": 0.97, "arabe": 0.97}


def test_le_corpus_couvre_les_quatre_langues():
    assert len(CORPUS) >= 60
    assert {c["langue"] for c in CORPUS} == set(MINIMUM)


def test_les_regles_ne_reculent_dans_aucune_langue():
    notes, gaps = score(lambda t: rules_extract([t])[0])
    low = {k: v for k, v in notes.items() if v < MINIMUM[k]}
    assert not low, "\n".join([str(low), *gaps])


@pytest.mark.parametrize("texte,attendu", [
    ("budget 80 melyoun", 800_000),
    ("ميزانيتي 2 مليون درهم", 2_000_000),
    ("مليون درهم", 1_000_000),
    ("budget 45 millions de centimes", 450_000),
    ("budget 5 millions de centimes", 50_000),
])
def test_budget_lu_par_les_regles_seules(texte, attendu):
    """EX-IAE-003 (CA-IAE-003)."""
    criteres, preuves = rules_extract([texte])
    assert criteres["budget_max"] == attendu
    assert preuves["budget_max"]


@pytest.mark.parametrize("texte", ["un million de mercis", "Budget : 3 chambres", "2 millions d'habitants à Rabat"])
def test_un_million_qui_n_est_pas_un_prix(texte):
    assert "budget_max" not in rules_extract([texte])[0]
