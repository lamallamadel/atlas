"""Entraînement gagné / perdu et prédiction alignée par nom de variable."""

import random

import pytest

import app as app_module
from services.model_registry import ModelRegistry
from services.prediction_service import FeatureVersionMismatch, PredictionService
from services.training_service import TrainingService, vectorize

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
    client = app_module.app.test_client()

    assert client.post('/api/v1/model/train', json={'org_id': 'platform'}).status_code == 400
    trained = client.post(
        '/api/v1/model/train',
        json={'org_id': 'platform', 'feature_version': VERSION, 'samples': synthetic_samples()},
    ).get_json()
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
