"""Entraînement du modèle de conversion (gagné contre perdu).

Le jeu d'entraînement est fourni par le backend : un exemple par dossier clos, avec ses variables
figées à l'horizon d'observation (voir ``ConversionFeatures`` côté Java) et son issue (1 gagné,
0 perdu). Le service ne lit plus la base : une seule définition des variables, côté backend, pour
l'entraînement et la prédiction.
"""

import logging
import os
from typing import Dict, List, Tuple

import numpy as np
from sklearn.ensemble import RandomForestClassifier
from sklearn.metrics import (
    accuracy_score,
    brier_score_loss,
    confusion_matrix,
    f1_score,
    precision_score,
    recall_score,
    roc_auc_score,
)
from sklearn.model_selection import train_test_split

from services.model_registry import ModelRegistry

logger = logging.getLogger(__name__)

HYPERPARAMETERS = {
    'n_estimators': 200,
    'max_depth': 8,
    'min_samples_split': 10,
    'min_samples_leaf': 5,
}


def vectorize(rows: List[Dict[str, float]], feature_names: List[str]) -> np.ndarray:
    """Aligne les variables par nom ; une variable absente vaut 0 (indicateur non présent)."""
    return np.array(
        [[float(row.get(name, 0.0) or 0.0) for name in feature_names] for row in rows],
        dtype=float,
    )


class TrainingService:
    def __init__(self, model_registry: ModelRegistry):
        self.model_registry = model_registry
        self.min_samples = int(os.getenv('ML_MIN_SAMPLES', '300'))
        self.min_per_class = int(os.getenv('ML_MIN_PER_CLASS', '30'))

    def train_model(self, org_id: str, samples: List[dict], feature_version: str) -> dict:
        if not feature_version:
            return {'status': 'error', 'org_id': org_id, 'error': 'feature_version is required'}

        rows, labels, rejected = self._parse(samples)
        won = int(sum(labels))
        lost = len(labels) - won
        if len(labels) < self.min_samples or won < self.min_per_class or lost < self.min_per_class:
            return {
                'status': 'insufficient_data',
                'org_id': org_id,
                'message': (
                    f'Need {self.min_samples} samples with at least {self.min_per_class} won and'
                    f' {self.min_per_class} lost, got {won} won and {lost} lost'
                ),
                'won': won,
                'lost': lost,
                'rejected': rejected,
            }

        feature_names = sorted({name for row in rows for name in row})
        X = vectorize(rows, feature_names)
        y = np.array(labels, dtype=int)

        X_train, X_test, y_train, y_test = train_test_split(
            X, y, test_size=0.2, random_state=42, stratify=y
        )
        model = RandomForestClassifier(random_state=42, n_jobs=-1, **HYPERPARAMETERS)
        model.fit(X_train, y_train)

        metrics = self._evaluate(model, X_test, y_test)
        metrics['base_rate'] = round(float(y.mean()), 4)

        metadata = {
            'org_id': org_id,
            'feature_names': feature_names,
            'feature_version': feature_version,
            'label': 'won_vs_lost',
            'training_data_size': len(labels),
            'class_counts': {'won': won, 'lost': lost},
            'test_size': int(len(y_test)),
            'metrics': metrics,
            'model_type': 'RandomForestClassifier',
            'hyperparameters': HYPERPARAMETERS,
        }
        version = self.model_registry.save_model(org_id, model, metadata)
        logger.info('Model %s trained for %s on %d samples: %s', version, org_id, len(labels), metrics)
        return {
            'status': 'success',
            'org_id': org_id,
            'version': version,
            'feature_version': feature_version,
            'metrics': metrics,
            'training_data_size': len(labels),
            'rejected': rejected,
        }

    @staticmethod
    def _parse(samples: List[dict]) -> Tuple[List[Dict[str, float]], List[int], int]:
        rows, labels, rejected = [], [], 0
        for sample in samples or []:
            features = sample.get('features') if isinstance(sample, dict) else None
            label = sample.get('label') if isinstance(sample, dict) else None
            if not isinstance(features, dict) or not features or label not in (0, 1):
                rejected += 1
                continue
            try:
                rows.append({str(k): float(v) for k, v in features.items() if v is not None})
            except (TypeError, ValueError):
                rejected += 1
                continue
            labels.append(int(label))
        return rows, labels, rejected

    @staticmethod
    def _evaluate(model, X_test: np.ndarray, y_test: np.ndarray) -> dict:
        y_pred = model.predict(X_test)
        y_proba = model.predict_proba(X_test)[:, 1]
        metrics = {
            'precision': float(precision_score(y_test, y_pred, zero_division=0)),
            'recall': float(recall_score(y_test, y_pred, zero_division=0)),
            'f1_score': float(f1_score(y_test, y_pred, zero_division=0)),
            'accuracy': float(accuracy_score(y_test, y_pred)),
            # Fiabilité des probabilités : plus bas = mieux (0,25 = pile ou face).
            'brier_score': float(brier_score_loss(y_test, y_proba)),
        }
        metrics['roc_auc'] = (
            float(roc_auc_score(y_test, y_proba)) if len(set(y_test.tolist())) > 1 else None
        )
        cm = confusion_matrix(y_test, y_pred, labels=[0, 1])
        metrics['confusion_matrix'] = {
            'true_negatives': int(cm[0][0]),
            'false_positives': int(cm[0][1]),
            'false_negatives': int(cm[1][0]),
            'true_positives': int(cm[1][1]),
        }
        return {k: (round(v, 4) if isinstance(v, float) else v) for k, v in metrics.items()}
