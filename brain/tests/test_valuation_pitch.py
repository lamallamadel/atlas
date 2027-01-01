import asyncio
import json

from fastapi.testclient import TestClient

from main import app

from match import valuation_pitch
from match.valuation_pitch import ValuationPitchRequest, valuation_pitch_prompt

HEADERS = {"X-API-Key": "test-key"}


def body(**kw):
    base = dict(
        type_bien="appartement", transaction="vente", ville="Tanger", quartier="Malabata", zone="quartier",
        surface=100, etage="4e étage et plus, avec ascenseur", etat="bon état",
        fourchette_basse=1_320_000, mediane=1_440_000, fourchette_haute=1_560_000, prix_m2=14_400,
        comparables=9, fiabilite="bonne",
        corrections=[{"nom": "surface", "pourcentage": -0.5, "detail": "surface médiane des comparables : 98 m²"},
                     {"nom": "étage", "pourcentage": 1.5}],
    )
    base.update(kw)
    return base


def test_la_consigne_ne_porte_que_le_calcul():
    prompt = valuation_pitch_prompt(ValuationPitchRequest(**body()))
    facts = json.loads(prompt.split("Calcul :\n", 1)[1])
    assert facts["mediane"] == 1_440_000 and facts["comparables"] == 9
    # Rien d'autre que les champs déclarés : aucune annonce comparable, aucun annonceur.
    assert set(facts) == set(body()) | {"devise"}
    assert "Tu ne calcules rien" in prompt
    assert "Ne cite aucune agence" in prompt


def test_un_champ_non_declare_est_refuse_par_le_contrat():
    # Le contrat n'a pas de champ pour une annonce comparable : il est ignoré, il ne part pas au modèle.
    req = ValuationPitchRequest(**body(annonceur="Agence Océan", titre_comparable="Villa Cap Spartel"))
    prompt = valuation_pitch_prompt(req)
    assert "Agence Océan" not in prompt and "Cap Spartel" not in prompt


def test_location_dit_que_les_montants_sont_des_loyers():
    prompt = valuation_pitch_prompt(ValuationPitchRequest(**body(transaction="location")))
    assert "loyers par mois" in prompt


def test_sans_moteur_aucun_texte(monkeypatch):
    async def none(_):
        return None
    monkeypatch.setattr(valuation_pitch, "_call_llm", none)
    out = asyncio.run(valuation_pitch.write_valuation_pitch(ValuationPitchRequest(**body())))
    assert out.texte is None and out.moteur is None


def test_endpoint_rend_le_texte_du_moteur(monkeypatch):
    async def fake(_):
        return "Le bien se situe au cœur de la fourchette.", "anthropic"
    monkeypatch.setattr(valuation_pitch, "_call_llm", fake)
    r = TestClient(app).post("/api/match/argumentaire-estimation", headers=HEADERS, json=body())
    assert r.status_code == 200
    assert r.json() == {"texte": "Le bien se situe au cœur de la fourchette.", "moteur": "anthropic"}


def test_endpoint_refuse_moins_de_trois_comparables_et_sans_cle():
    client = TestClient(app)
    assert client.post("/api/match/argumentaire-estimation", headers=HEADERS, json=body(comparables=2)).status_code == 422
    assert client.post("/api/match/argumentaire-estimation", json=body()).status_code in (401, 403)


def test_texte_vide_compte_comme_un_echec():
    try:
        valuation_pitch._texte({"texte": "   "})
    except ValueError:
        return
    raise AssertionError("un texte vide doit être refusé")
