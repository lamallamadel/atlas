"""Consigne de rédaction d'une description : pas de remplissage, pas de rubriques vides ni de noms techniques."""

import re

from vision.aggregate import build_facts, build_profile
from vision.providers import description_prompt

FICHE = {
    "title": "Appartement 3 chambres", "category": "appartement", "type": "à vendre", "city": "Tanger",
    "district": "Malabata", "surface": 120.0, "price": 1850000.0, "currency": "MAD", "rooms": 4, "bedrooms": 3,
    "bathrooms": 2, "floor": 3,
}
RICHE = {
    **FICHE, "year_built": 2019, "total_floors": 6, "furnished": False,
    "features": ["terrasse", "parking", "ascenseur", "climatisation", "piscine", "jardin", "concierge"],
}


def _prompt(declared, **kw):
    return description_prompt(build_facts(build_profile([]), declared), "fr", **kw)


def test_length_follows_what_there_is_to_say():
    assert "2 ou 3 phrases" in _prompt(FICHE)
    assert "4 ou 5 phrases" in _prompt(RICHE)
    many = {**RICHE, "features": [f"équipement {i}" for i in range(12)]}
    assert "6 à 8 phrases" in _prompt(many)
    assert "2 phrases courtes" in _prompt(many, short=True)


def test_no_word_count_is_asked():
    # Un modèle qui réfléchit compte les mots un par un et y épuise sa réponse (8 192 jetons).
    for prompt in (_prompt(FICHE), _prompt(RICHE), _prompt(RICHE, short=True)):
        assert not re.search(r"\d+ mots", prompt)


def test_empty_headings_are_not_sent():
    prompt = _prompt(FICHE)
    assert "photographiees" not in prompt and "visibles" not in prompt
    assert "[]" not in prompt


def test_facts_have_french_names():
    prompt = _prompt(RICHE)
    assert '"quartier": "Malabata"' in prompt
    assert '"chambres": 3' in prompt
    for technical in ("district", "bedrooms", "year_built", "furnished", "features"):
        assert technical not in prompt


def test_price_is_left_to_the_listing():
    prompt = _prompt(FICHE)
    assert "1850000" not in prompt and "MAD" not in prompt


def test_ground_floor_and_unfurnished_are_kept():
    prompt = _prompt({**FICHE, "floor": 0, "furnished": False})
    assert '"etage": 0' in prompt
    assert '"meuble": false' in prompt


def test_other_languages_keep_their_name():
    assert "en arabe" in description_prompt({"city": "Tanger"}, "ar")
