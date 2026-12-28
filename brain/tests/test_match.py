import pytest
from fastapi.testclient import TestClient

from main import app, settings
from match.engine import Bien, Criteria, exclusion_reason, match, score_bien

client = TestClient(app)
HEADERS = {"X-API-Key": settings.api_key, "X-LLM-Allowed": "1"}


def bien(**kw) -> Bien:
    base = {"id": 1, "type": "SALE", "category": "APARTMENT", "city": "Tanger", "price": 1_000_000, "surface": 90}
    base.update(kw)
    return Bien(**base)


# ─── Filtres éliminatoires ───────────────────────────────────────────────────

@pytest.mark.parametrize("criteres,b,reason", [
    (Criteria(transaction_types=["RENT"]), bien(type="SALE"), "type de transaction"),
    (Criteria(categories=["HOUSE"]), bien(category="APARTMENT"), "catégorie"),
    (Criteria(cities=["Rabat"]), bien(city="Tanger"), "ville"),
    (Criteria(budget_max=900_000), bien(price=1_000_000), "budget"),  # +11 % > tolérance
])
def test_exclusions(criteres, b, reason):
    assert exclusion_reason(criteres, b) == reason


def test_pas_d_exclusion_dans_la_tolerance_et_variantes():
    assert exclusion_reason(Criteria(budget_max=950_000), bien(price=1_000_000)) is None  # +5 %
    assert exclusion_reason(Criteria(transaction_types=["RENT"]), bien(type="RENTAL")) is None
    assert exclusion_reason(Criteria(cities=["tanger"]), bien(city="Tanger")) is None
    assert exclusion_reason(Criteria(cities=["Fès"]), bien(city="Fes")) is None


def test_categorie_en_code_ou_en_libelle():
    # Trouvé par le parcours Playwright 4 : l'annonce créée à l'écran porte APARTMENT,
    # la recherche de l'acheteur (démo, données anciennes) « Appartement ».
    assert exclusion_reason(Criteria(categories=["Appartement"]), bien(category="APARTMENT")) is None
    assert exclusion_reason(Criteria(categories=["APARTMENT"]), bien(category="Appartement")) is None
    assert exclusion_reason(Criteria(categories=["Local commercial"]), bien(category="COMMERCIAL")) is None
    assert exclusion_reason(Criteria(categories=["Villa"]), bien(category="APARTMENT")) == "catégorie"


def test_une_categorie_confirmee_passe_avant_une_categorie_inconnue():
    for criteria in (Criteria(categories=["APARTMENT"]), Criteria(categories=["APARTMENT"], cities=["Tanger"], budget_max=1_000_000)):
        connue = score_bien(criteria, bien(category="APARTMENT"))
        inconnue = score_bien(criteria, bien(category="Residential"))
        assert connue.score_match > inconnue.score_match


def test_une_categorie_inconnue_reste_avec_une_alerte():
    # Revue agent, point 10 : un appartement rangé en « Residential » disparaissait des propositions.
    c = Criteria(categories=["APARTMENT"], cities=["Tanger"])
    for value, alert in (("Residential", "« Residential »"), (None, "non renseignée"), ("  ", "non renseignée")):
        assert exclusion_reason(c, bien(category=value)) is None
        r = score_bien(c, bien(category=value))
        assert any(alert in a and "à vérifier" in a for a in r.alertes)
        assert r.score_match < score_bien(c, bien(category="APARTMENT")).score_match
    # Une catégorie connue mais différente écarte toujours le bien.
    assert exclusion_reason(c, bien(category="LAND")) == "catégorie"
    assert exclusion_reason(Criteria(categories=["LAND"]), bien(category="Terrain")) is None


def test_les_biens_ecartes_sont_nommes():
    body = {
        "client_id": 7,
        "criteres": {"cities": ["Tanger"]},
        "biens": [bien(id=1).model_dump(), bien(id=2, city="Rabat").model_dump()],
    }
    r = client.post("/api/match/calculer", json=body, headers=HEADERS)
    assert r.json()["biens_exclus"] == [{"bien_id": 2, "raison": "ville"}]


# ─── Score et raisons ────────────────────────────────────────────────────────

def test_bien_parfait_100_avec_raisons_reelles():
    c = Criteria(budget_min=800_000, budget_max=1_100_000, surface_min=80, cities=["Tanger"],
                 furnished=True, equipments=["piscine"], accepted_conditions=["neuf", "bon_etat"])
    b = bien(vision_meuble=True, vision_etat="bon_etat", vision_equipements=["piscine"])
    r = score_bien(c, b)
    assert r.score_match == 100
    assert r.alertes == []
    assert "Dans le budget (1 000 000 MAD)" in r.raisons
    assert "Piscine (vu sur les photos)" in r.raisons
    assert "État : bon état" in r.raisons


def test_seuls_les_criteres_renseignes_comptent():
    r = score_bien(Criteria(surface_min=80), bien(surface=90))
    assert r.score_match == 100
    assert set(r.details) == {"surface"}


def test_depassement_de_budget_penalise():
    r = score_bien(Criteria(budget_max=1_000_000), bien(price=1_050_000))
    assert r.score_match == 50
    assert r.alertes == ["Dépasse le budget de 5 % (1 050 000 MAD)"]


def test_surface_trop_petite():
    r = score_bien(Criteria(surface_min=100), bien(surface=80))
    assert r.score_match == 64  # (80/100)²
    assert "Surface inférieure" in r.alertes[0]


def test_equipement_mentionne_vaut_moins_que_vu():
    c = Criteria(equipments=["parking", "vue mer"])
    vu = score_bien(c, bien(vision_equipements=["place de parking"], vision_vues=["vue sur la mer"]))
    declare = score_bien(c, bien(description="Garage et vue sur mer"))
    absent = score_bien(c, bien())
    assert vu.score_match == 100
    assert declare.score_match == 80
    assert "Parking (mentionné dans l'annonce)" in declare.raisons
    assert absent.score_match == 0
    assert "Vue mer : non trouvé" in absent.alertes


def test_photos_non_analysees_ne_sont_pas_inventees():
    r = score_bien(Criteria(furnished=True, accepted_conditions=["neuf"]), bien())
    assert r.score_match == 50
    assert "Meublé : non vérifié" in r.alertes
    assert "État non vérifié (photos non analysées)" in r.alertes
    assert r.raisons == []


def test_etat_et_meuble_contraires():
    r = score_bien(Criteria(furnished=False, accepted_conditions=["neuf"]),
                   bien(vision_meuble=True, vision_etat="a_renover"))
    assert r.score_match == 0
    assert "Meublé alors que non souhaité" in r.alertes


def test_fraude_et_doublon_penalises_sans_exclure():
    c = Criteria(surface_min=80)
    assert score_bien(c, bien(fraud_statut="FRAUDULEUX")).score_match == 70
    suspect = score_bien(c, bien(fraud_statut="SUSPECT", duplicate_statut="DOUBLON_CERTAIN"))
    assert suspect.score_match == 90
    assert suspect.alertes[0] == "Annonce signalée comme suspecte"
    assert "Doublon possible d'une autre annonce" in suspect.alertes


def test_tri_limite_et_comptage_des_exclus():
    c = Criteria(cities=["Tanger"], surface_min=100)
    biens = [bien(id=1, surface=100), bien(id=2, surface=60), bien(id=3, city="Rabat"), bien(id=4, surface=120)]
    results, excluded = match(c, biens, limit=2)
    assert [r.bien_id for r in results] == [1, 4]
    assert excluded == {"ville": 1}


# ─── Endpoint ────────────────────────────────────────────────────────────────

def test_endpoint():
    body = {
        "client_id": 7,
        "criteres": {"cities": ["Tanger"], "budget_max": 1_200_000},
        "biens": [bien(id=1).model_dump(), bien(id=2, city="Rabat").model_dump()],
    }
    r = client.post("/api/match/calculer", json=body, headers=HEADERS)
    assert r.status_code == 200
    data = r.json()
    assert [m["bien_id"] for m in data["matches"]] == [1]
    assert data["exclus"] == {"ville": 1}
    assert data["total_biens"] == 2


def test_endpoint_sans_critere_refuse():
    r = client.post("/api/match/calculer", json={"client_id": 7, "biens": []}, headers=HEADERS)
    assert r.status_code == 422
    assert "critère" in r.json()["detail"]


def test_endpoint_budget_incoherent_refuse():
    body = {"client_id": 7, "criteres": {"budget_min": 2_000_000, "budget_max": 1_000_000}}
    assert client.post("/api/match/calculer", json=body, headers=HEADERS).status_code == 422


# ─── Matching inverse ────────────────────────────────────────────────────────

def test_acheteurs_pour_un_bien():
    body = {
        "bien": bien(id=9, price=1_000_000, surface=90).model_dump(),
        "acheteurs": [
            {"client_id": 1, "criteres": {"cities": ["Tanger"], "budget_max": 1_100_000}},   # 100
            {"client_id": 2, "criteres": {"cities": ["Rabat"]}},                           # exclu
            {"client_id": 3, "criteres": {"surface_min": 150}},                            # 36 < seuil
            {"client_id": 4, "criteres": {}},                                              # ignoré
            {"client_id": 5, "criteres": {"budget_max": 1_000_000, "surface_min": 100}},  # 81
        ],
        "seuil": 60,
    }
    r = client.post("/api/match/acheteurs", json=body, headers=HEADERS)
    assert r.status_code == 200
    data = r.json()
    assert [x["client_id"] for x in data["resultats"]] == [1, 5]
    assert data["resultats"][0]["score_match"] == 100
    assert data["exclus"] == 1
    assert data["sous_seuil"] == 1
    assert "Ville recherchée (Tanger)" in data["resultats"][0]["raisons"]


def test_seasonal_rental_counts_as_rent():
    assert exclusion_reason(Criteria(transaction_types=["RENT"]), bien(type="SEASONAL")) is None


# ─── Caractéristiques déclarées (lot 6) ──────────────────────────────────────

def test_rooms_and_bedrooms_score_and_explain():
    c = Criteria(rooms_min=3, bedrooms_min=2)
    ok = score_bien(c, bien(rooms=4, bedrooms=2))
    assert ok.score_match == 100
    assert "4 pièces (minimum 3)" in ok.raisons
    short = score_bien(c, bien(rooms=2, bedrooms=2))
    assert short.score_match < 100
    assert any("Seulement 2 pièces pour 3" in a for a in short.alertes)
    unknown = score_bien(c, bien())
    assert unknown.details["pieces"] == 0.5
    assert "Nombre de pièces non renseigné" in unknown.alertes


def test_declared_equipment_ranks_between_photos_and_free_text():
    c = Criteria(equipments=["piscine"])
    photos = score_bien(c, bien(vision_equipements=["piscine"], declared_equipements=["piscine"]))
    declared = score_bien(c, bien(declared_equipements=["piscine"]))
    text = score_bien(c, bien(description="Belle villa avec piscine"))
    none = score_bien(c, bien())
    assert photos.details["equipements"] == 1.0
    assert declared.details["equipements"] == 0.9
    assert text.details["equipements"] == 0.8
    assert none.details["equipements"] == 0.0
    assert "Piscine (déclaré dans l'annonce)" in declared.raisons
    assert "Piscine : non trouvé" in none.alertes


def test_declared_furnished_and_condition_fill_in_when_photos_are_missing_and_disagreement_is_flagged():
    c = Criteria(furnished=True, accepted_conditions=["bon_etat"])
    r = score_bien(c, bien(declared_meuble=True, declared_etat="bon_etat"))
    assert r.details["meuble"] == 0.9 and r.details["etat"] == 0.9
    assert "Meublé (déclaré dans l'annonce)" in r.raisons
    # Les photos priment, et un désaccord avec l'annonce est signalé.
    d = score_bien(c, bien(vision_meuble=False, declared_meuble=True, vision_etat="a_renover", declared_etat="bon_etat"))
    assert d.details["meuble"] == 0.0 and d.details["etat"] == 0.0
    assert "Les photos et l'annonce ne s'accordent pas sur le meublé" in d.alertes
    assert any("Les photos montrent un état « à rénover »" in a for a in d.alertes)


def test_pets_refused_excludes_and_silence_only_warns():
    c = Criteria(pets_required=True)
    assert exclusion_reason(c, bien(pets_allowed=False)) == "animaux refusés"
    assert exclusion_reason(c, bien(pets_allowed=None)) is None
    assert "Animaux acceptés" in score_bien(c, bien(pets_allowed=True)).raisons
    assert "Animaux : non précisé par l'annonce" in score_bien(c, bien()).alertes
    assert exclusion_reason(Criteria(pets_required=None), bien(pets_allowed=False)) is None


def test_distance_to_the_wanted_area_is_explained_and_far_ones_excluded():
    c = Criteria(center_lat=35.7595, center_lng=-5.8340, max_distance_km=5)
    near = score_bien(c, bien(latitude=35.7700, longitude=-5.8340))  # ≈ 1,2 km
    assert any(r.startswith("À 1,2 km du secteur") for r in near.raisons)
    assert near.details["localisation"] > 0.9
    mid = score_bien(c, bien(latitude=35.8300, longitude=-5.8340))  # ≈ 7,9 km : au-delà du rayon
    assert mid.details["localisation"] < 0.7 and any("au-delà des 5 km" in a for a in mid.alertes)
    assert exclusion_reason(c, bien(latitude=36.2, longitude=-5.8340)) == "distance"
    unknown = score_bien(c, bien())
    assert unknown.details["localisation"] == 0.5
    assert exclusion_reason(c, bien()) is None


def test_districts_match_without_accents_and_unknown_is_not_invented():
    c = Criteria(districts=["Malabata"])
    assert score_bien(c, bien(district="MALABATA")).details["localisation"] == 1.0
    assert score_bien(c, bien(district="Marshan")).details["localisation"] == 0.3
    r = score_bien(c, bien())
    assert r.details["localisation"] == 0.5 and "Quartier non renseigné" in r.alertes


def test_incomplete_center_is_ignored_and_new_criteria_count_as_non_empty():
    assert not Criteria(center_lat=35.0).has_center
    assert Criteria(rooms_min=2).is_empty() is False
    assert Criteria(pets_required=True).is_empty() is False
    assert Criteria().is_empty() is True


# ─── Monnaies ────────────────────────────────────────────────────────────────

def test_un_prix_en_euros_n_est_jamais_compare_a_un_budget_en_dirhams():
    # 450 000 EUR était jugé « Dans le budget » d'une cliente à 480 000 MAD.
    c = Criteria(budget_max=480_000, cities=["Tanger"])
    r = score_bien(c, bien(price=450_000, currency="EUR"))
    assert not any("budget (" in x for x in r.raisons)
    assert any("à convertir" in a for a in r.alertes)
    assert r.score_match < score_bien(c, bien(price=450_000, currency="MAD")).score_match
    # Un montant plus grand dans une autre monnaie n'exclut pas non plus : on ne sait pas.
    assert exclusion_reason(c, bien(price=900_000, currency="EUR")) is None
    assert exclusion_reason(c, bien(price=900_000, currency="mad")) == "budget"
