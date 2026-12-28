"""Prédiction de l'issue d'un dossier avec le modèle actif.

Les variables sont alignées par nom sur celles de l'entraînement (métadonnées du modèle). Une
version de variables différente de celle du modèle est refusée : mieux vaut aucun score qu'un score
calculé sur des colonnes décalées.
"""

import logging
from typing import Dict, List, Optional

import numpy as np

from conversion.registry import ModelRegistry
from conversion.training import vectorize

logger = logging.getLogger(__name__)


class FeatureVersionMismatch(ValueError):
    pass


class PredictionService:
    def __init__(self, model_registry: ModelRegistry):
        self.model_registry = model_registry

    def predict(
        self, features: Dict, org_id: str = 'default', feature_version: Optional[str] = None
    ) -> Dict:
        model = self.model_registry.load_model(org_id)
        metadata = self.model_registry.load_metadata(org_id)
        feature_names = metadata.get('feature_names') or []
        expected = metadata.get('feature_version')
        if not feature_names or not expected:
            raise FeatureVersionMismatch(
                'Active model has no feature metadata; retrain it with the current backend'
            )
        if feature_version != expected:
            raise FeatureVersionMismatch(
                f'Model expects features {expected}, got {feature_version}'
            )

        vector = vectorize([features or {}], feature_names)
        proba = model.predict_proba(vector)[0]
        probability = float(proba[1]) if len(proba) > 1 else 0.0
        return {
            'prediction': int(probability >= 0.5),
            'conversion_probability': round(probability, 4),
            'confidence': round(float(np.max(proba)), 4),
            'level': self._level(probability, metadata),
            'base_rate': metadata.get('metrics', {}).get('base_rate'),
            'model_version': self.model_registry.get_active_model_version(org_id),
            'feature_version': expected,
            'recommended_action': self._recommended_action(probability),
            'unknown_features': sorted(set(features or {}) - set(feature_names)),
            'feature_contributions': self._contributions(
                model, feature_names, vector[0], probability, metadata.get('reference') or {}
            ),
        }

    def predict_batch(
        self, batch: List[Dict], org_id: str = 'default', feature_version: Optional[str] = None
    ) -> List[Dict]:
        results = []
        for features in batch:
            try:
                results.append(self.predict(features, org_id, feature_version))
            except Exception as e:  # noqa: BLE001 - une ligne en erreur n'arrête pas le lot
                logger.error('Batch prediction error: %s', e)
                results.append({'error': 'prediction failed'})
        return results

    def get_feature_importance(self, org_id: str = 'default') -> Dict:
        model = self.model_registry.load_model(org_id)
        metadata = self.model_registry.load_metadata(org_id)
        names = metadata.get('feature_names') or []
        importances = self._importances(model)
        if importances is None or len(names) != len(importances):
            return {'error': 'Model does not support feature importance'}
        ranked = sorted(zip(names, importances), key=lambda x: x[1], reverse=True)
        return {
            'features': [
                {'feature': name, 'importance': float(value), 'rank': rank + 1}
                for rank, (name, value) in enumerate(ranked)
            ],
            'model_version': self.model_registry.get_active_model_version(org_id),
            'feature_version': metadata.get('feature_version'),
        }

    @staticmethod
    def _level(probability: float, metadata: dict) -> str:
        """Trois niveaux, relatifs au taux de gain observé : pas de pourcentage trompeur."""
        base = float(metadata.get('metrics', {}).get('base_rate') or 0.5)
        if probability >= min(0.95, base * 1.5):
            return 'HIGH'
        if probability <= base * 0.5:
            return 'LOW'
        return 'MEDIUM'

    @staticmethod
    def _recommended_action(probability: float) -> str:
        if probability >= 0.7:
            return 'HIGH_PRIORITY'
        if probability >= 0.5:
            return 'MEDIUM_PRIORITY'
        if probability >= 0.3:
            return 'NURTURE'
        return 'LOW_PRIORITY'

    @staticmethod
    def _importances(model) -> Optional[np.ndarray]:
        """Importance moyenne des forêts sous la calibration (ou de la forêt seule)."""
        if hasattr(model, 'feature_importances_'):
            return np.asarray(model.feature_importances_)
        forests = [
            getattr(c, 'estimator', None) for c in getattr(model, 'calibrated_classifiers_', [])
        ]
        values = [f.feature_importances_ for f in forests if hasattr(f, 'feature_importances_')]
        return np.mean(values, axis=0) if values else None

    @staticmethod
    def _contributions(
        model,
        feature_names: List[str],
        vector: np.ndarray,
        probability: float,
        reference: Dict[str, float],
        top: int = 3,
        min_effect: float = 0.01,
    ) -> List[Dict]:
        """Ce qui pèse pour ce dossier : la probabilité change de combien si une variable reprend
        sa valeur ordinaire (médiane de l'entraînement) ? Positif : la variable aide ce dossier."""
        if not reference:
            return []
        rows, changed = [], []
        for i, name in enumerate(feature_names):
            ref = float(reference.get(name, 0.0))
            if vector[i] == ref:
                continue
            row = vector.copy()
            row[i] = ref
            rows.append(row)
            changed.append((name, float(vector[i]), ref))
        if not rows:
            return []
        others = model.predict_proba(np.array(rows))[:, 1]
        items = [
            {
                'feature': name,
                'value': value,
                'reference': ref,
                'effect': round(probability - float(p), 4),
            }
            for (name, value, ref), p in zip(changed, others)
            if abs(probability - float(p)) >= min_effect
        ]
        return sorted(items, key=lambda x: abs(x['effect']), reverse=True)[:top]
