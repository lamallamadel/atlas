"""Entraînement gagné / perdu et prédiction alignée par nom de variable."""

import random

import pytest

from fastapi.testclient import TestClient

import conversion.router as app_module
from conversion.prediction import FeatureVersionMismatch, PredictionService
from conversion.registry import ModelRegistry
from conversion.training import TrainingService, vectorize
from main import app, settings

VERSION = 'v2-h72'


def synthetic_samples(n=400, seed=7):
    """Un premier contact rapide et un rendez-vous font gagner ; le reste est du bruit."""
    rng = random.Random(seed)
    samples = []
    for _ in range(n):
        minutes = rng.choice([5, 20, 60, 600, 4320])
        appointments = rng.choice([0, 0, 1, 2])
        source = rng.choice(['WEB', 'PHONE', 'REFERRAL'])
        won = (minutes <= 60 and appointments > 0) or rng.random() < 0.1
        features = {
            'first_contact_minutes': float(minutes),
            'appointments': float(appointments),
            'inbound_messages': float(rng.randint(0, 5)),
            f'source:{source}': 1.0,
        }
        samples.append({'features': features, 'label': 1 if won else 0})
    return samples


@pytest.fixture
def registry(tmp_path):
    return ModelRegistry(str(tmp_path))


@pytest.fixture
def trainer(registry, monkeypatch):
    monkeypatch.setenv('ML_MIN_SAMPLES', '100')
    monkeypatch.setenv('ML_MIN_PER_CLASS', '20')
    return TrainingService(registry)


def test_vectorize_aligns_by_name_and_fills_missing_with_zero():
    names = ['a', 'b', 'source:WEB']
    assert vectorize([{'b': 2, 'a': 1}, {'source:WEB': 1}], names).tolist() == [
        [1.0, 2.0, 0.0],
        [0.0, 0.0, 1.0],
    ]


def test_too_few_samples_or_one_class_is_refused(trainer):
    only_won = [s for s in synthetic_samples() if s['label'] == 1]
    result = trainer.train_model('platform', only_won, VERSION)
    assert result['status'] == 'insufficient_data'
    assert result['lost'] == 0


def test_invalid_samples_are_rejected_not_guessed(trainer):
    samples = synthetic_samples() + [
        {'features': {}, 'label': 1},
        {'features': {'a': 1}, 'label': 'WON'},
        {'label': 0},
    ]
    result = trainer.train_model('platform', samples, VERSION)
    assert result['status'] == 'success'
    assert result['rejected'] == 3


def test_training_stores_feature_names_and_version_and_learns_the_signal(trainer, registry):
    result = trainer.train_model('platform', synthetic_samples(), VERSION)
    assert result['status'] == 'success'
    assert result['metrics']['roc_auc'] > 0.7
    assert 0 < result['metrics']['brier_score'] < 0.25

    metadata = registry.load_metadata('platform')
    assert metadata['feature_version'] == VERSION
    assert metadata['label'] == 'won_vs_lost'
    assert 'market_activity_score' not in metadata['feature_names']
    assert metadata['feature_names'] == sorted(metadata['feature_names'])

    predictor = PredictionService(registry)
    fast = predictor.predict(
        {'first_contact_minutes': 5, 'appointments': 1, 'source:WEB': 1}, 'platform', VERSION
    )
    slow = predictor.predict(
        {'first_contact_minutes': 4320, 'appointments': 0, 'source:WEB': 1}, 'platform', VERSION
    )
    assert fast['conversion_probability'] > slow['conversion_probability']
    assert fast['level'] in ('HIGH', 'MEDIUM', 'LOW')
    assert fast['feature_version'] == VERSION

    # L'ordre des clés ne change rien : l'alignement se fait par nom.
    reordered = predictor.predict(
        {'source:WEB': 1, 'appointments': 1, 'first_contact_minutes': 5}, 'platform', VERSION
    )
    assert reordered['conversion_probability'] == fast['conversion_probability']

    unknown = predictor.predict({'first_contact_minutes': 5, 'mystery': 3}, 'platform', VERSION)
    assert unknown['unknown_features'] == ['mystery']


def test_prediction_refuses_another_feature_version(trainer, registry):
    trainer.train_model('platform', synthetic_samples(), VERSION)
    with pytest.raises(FeatureVersionMismatch):
        PredictionService(registry).predict({'appointments': 1}, 'platform', 'v2-h48')


def test_api_train_then_predict(tmp_path, monkeypatch):
    monkeypatch.setenv('ML_MIN_SAMPLES', '100')
    monkeypatch.setenv('ML_MIN_PER_CLASS', '20')
    registry = ModelRegistry(str(tmp_path))
    monkeypatch.setattr(app_module, 'model_registry', registry)
    monkeypatch.setattr(app_module, 'training_service', TrainingService(registry))
    monkeypatch.setattr(app_module, 'prediction_service', PredictionService(registry))
    client = TestClient(app, headers={'X-API-Key': settings.api_key})

    assert client.post('/api/v1/model/train', json={'org_id': 'platform'}).status_code == 400
    trained = client.post(
        '/api/v1/model/train',
        json={'org_id': 'platform', 'feature_version': VERSION, 'samples': synthetic_samples()},
    ).json()
    assert trained['status'] == 'success'

    ok = client.post(
        '/api/v1/predict',
        json={'org_id': 'platform', 'feature_version': VERSION, 'features': {'appointments': 1}},
    )
    assert ok.status_code == 200
    mismatch = client.post(
        '/api/v1/predict',
        json={'org_id': 'platform', 'feature_version': 'v1', 'features': {'appointments': 1}},
    )
    assert mismatch.status_code == 409
    none = client.post(
        '/api/v1/predict',
        json={'org_id': 'other', 'feature_version': VERSION, 'features': {}},
    )
    assert none.status_code == 404

    # Une seule formation à la fois ; sans la clé du brain, rien ne répond.
    with app_module._training:
        busy = client.post('/api/v1/model/train', json={'samples': []})
        assert busy.status_code == 409
    assert TestClient(app).get('/api/v1/model/info').status_code in (401, 403)
    info = client.get('/api/v1/model/info', params={'org_id': 'platform'}).json()
    assert info['version'] == trained['version']


def noise_samples(n=400, seed=3):
    """Aucun lien entre les variables et l'issue."""
    rng = random.Random(seed)
    return [
        {
            'features': {
                'first_contact_minutes': float(rng.choice([5, 60, 4320])),
                'appointments': float(rng.choice([0, 1])),
            },
            'label': 1 if rng.random() < 0.3 else 0,
        }
        for _ in range(n)
    ]


def test_a_model_no_better_than_the_average_is_kept_but_never_activated(trainer, registry):
    good = trainer.train_model('platform', synthetic_samples(), VERSION)
    assert good['status'] == 'success'
    assert good['gate']['passed'] is True
    active = registry.get_active_model_version('platform')

    bad = trainer.train_model('platform', noise_samples(), VERSION)
    assert bad['status'] == 'rejected'
    assert bad['gate']['passed'] is False
    assert bad['gate']['reasons']
    # Le modèle utile reste en service.
    assert registry.get_active_model_version('platform') == active
    assert {v['version'] for v in registry.list_versions('platform')} >= {active, bad['version']}


def test_metrics_compare_with_the_average_and_show_reliability(trainer):
    m = trainer.train_model('platform', synthetic_samples(), VERSION)['metrics']
    assert m['brier_score'] < m['brier_baseline']
    assert m['brier_skill'] > 0.05
    bins = m['reliability']
    assert bins and sum(b['count'] for b in bins) == 80
    assert all(0 <= b['predicted'] <= 1 and 0 <= b['observed'] <= 1 for b in bins)


def test_explanation_says_what_helps_or_hurts_this_dossier(trainer, registry):
    trainer.train_model('platform', synthetic_samples(), VERSION)
    predictor = PredictionService(registry)
    # Rendez-vous pris mais premier contact au bout de 3 jours.
    slow = predictor.predict(
        {'first_contact_minutes': 4320, 'appointments': 1, 'source:WEB': 1}, 'platform', VERSION
    )
    factors = slow['feature_contributions']
    assert 1 <= len(factors) <= 3
    by_name = {f['feature']: f for f in factors}
    # Le contact tardif pèse contre ce dossier.
    assert by_name['first_contact_minutes']['effect'] < 0
    fast = predictor.predict(
        {'first_contact_minutes': 5, 'appointments': 2, 'source:WEB': 1}, 'platform', VERSION
    )
    assert any(f['effect'] > 0 for f in fast['feature_contributions'])
    importance = predictor.get_feature_importance('platform')
    assert importance['features'][0]['rank'] == 1


def test_the_no_show_model_lives_beside_the_other_one(tmp_path, monkeypatch):
    registry = ModelRegistry(str(tmp_path))
    monkeypatch.setattr(app_module, 'prediction_service', PredictionService(registry))
    trainer = TrainingService(registry)
    trainer.min_samples, trainer.min_per_class = 100, 20
    monkeypatch.setattr(app_module, 'training_service', trainer)
    client = TestClient(app, headers={'X-API-Key': settings.api_key})

    body = {'features': {'appointments': 1.0}, 'feature_version': 'ns-v1'}
    assert client.post('/api/v1/model/predict/no-show', json=body).status_code == 404

    done = client.post(
        '/api/v1/model/train/no-show',
        json={'samples': synthetic_samples(), 'feature_version': 'ns-v1'},
    ).json()
    assert done['status'] == 'success' and done['org_id'] == 'platform-no-show'
    result = client.post('/api/v1/model/predict/no-show', json=body).json()
    assert 0 <= result['probability'] <= 1
    # Le modèle gagné / perdu n'est pas touché.
    assert registry.get_active_model_version('platform') is None


def test_une_erreur_interne_ne_donne_pas_son_detail(monkeypatch):
    from fastapi.testclient import TestClient

    import conversion.router as conv
    from config import settings
    from main import app

    def panne(*_):
        raise RuntimeError("/app/models/secret-interne")

    monkeypatch.setattr(conv.model_registry, "get_model_info", panne)
    r = TestClient(app).get("/api/v1/model/info", headers={"X-API-Key": settings.api_key})
    assert r.status_code == 500
    assert "secret-interne" not in r.text


def test_un_nom_recu_ne_sort_jamais_du_registre(tmp_path):
    from conversion.registry import ModelRegistry

    (tmp_path / "dehors").mkdir()
    (tmp_path / "dehors" / "model_v1.pkl").write_bytes(b"x")
    registre = ModelRegistry(str(tmp_path / "modeles"))
    for nom in ("../dehors", "..", "/etc", "a/b", ""):
        with pytest.raises(ValueError):
            registre.save_model(nom, {"m": 1}, {})
        with pytest.raises((ValueError, FileNotFoundError)):
            registre.load_model(nom, "1")
        assert registre.list_versions(nom) == []
    version = registre.save_model("platform", {"m": 1}, {})
    assert registre.load_model("platform") == {"m": 1}
    with pytest.raises(FileNotFoundError):
        registre.load_model("platform", f"../platform/model_v{version}")
