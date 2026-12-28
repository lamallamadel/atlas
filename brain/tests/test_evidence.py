"""SF-27 A9 : ce qui appuie chaque critère lu dans les échanges."""

from match.extract import supports


def client(text):
    return {"source": "whatsapp", "texte": text}


def note(text):
    return {"source": "notes", "texte": text}


def test_client_words_found_by_the_rules():
    s = supports([client("Je cherche à Tanger, budget 900 000 dh max")],
                 {"cities": ["Tanger"], "budget_max": 900000.0},
                 {"cities": "à Tanger", "budget_max": "budget 900 000 dh"})
    assert s["cities"] == {"source": "whatsapp", "regles": True, "contredit": False}
    assert s["budget_max"]["regles"] and not s["budget_max"]["contredit"]


def test_a_value_only_the_model_deduced():
    s = supports([client("près de l'école des enfants")], {"surface_min": 90.0}, {"surface_min": "des enfants"})
    assert s["surface_min"] == {"source": "whatsapp", "regles": False, "contredit": False}


def test_two_budgets_contradict_each_other():
    s = supports([client("budget 900 000 dh max"), note("budget 700 000 dh max")],
                 {"budget_max": 900000.0}, {"budget_max": "budget 900 000 dh"})
    assert s["budget_max"]["contredit"]


def test_the_client_comes_before_the_note():
    texts = [note("cherche à Rabat"), client("cherche à Rabat")]
    assert supports(texts, {"cities": ["Rabat"]}, {"cities": "à Rabat"})["cities"]["source"] == "whatsapp"
    assert supports(texts[:1], {"cities": ["Rabat"]}, {"cities": "à Rabat"})["cities"]["source"] == "notes"
