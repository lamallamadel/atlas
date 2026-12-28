import os
import joblib
import json
import logging
import re
from datetime import datetime, timezone
from pathlib import Path
from typing import Dict, List, Optional

logger = logging.getLogger(__name__)

ORG_NAME = re.compile(r'[A-Za-z0-9][A-Za-z0-9_-]{0,99}')

class ModelRegistry:
    def __init__(self, base_path: str = None):
        self.base_path = Path(base_path or os.getenv('MODEL_PATH', './models'))
        self.active_models: Dict[str, dict] = {}
        self._load_active_models()
    
    def _load_active_models(self):
        registry_file = self.base_path / 'registry.json'
        if registry_file.exists():
            with open(registry_file, 'r') as f:
                self.active_models = json.load(f)
        else:
            self.active_models = {}
    
    def _save_registry(self):
        self.base_path.mkdir(parents=True, exist_ok=True)
        registry_file = self.base_path / 'registry.json'
        tmp = registry_file.with_suffix('.json.tmp')
        with open(tmp, 'w') as f:
            json.dump(self.active_models, f, indent=2)
        os.replace(tmp, registry_file)
    
    def _org_dir(self, org_id: str) -> Optional[Path]:
        """Dossier existant de ce nom ; le chemin vient du disque, jamais de la valeur reçue."""
        if not self.base_path.is_dir():
            return None
        return next((d for d in self.base_path.iterdir() if d.is_dir() and d.name == org_id), None)

    def _existing(self, org_id: str, name: str) -> Optional[Path]:
        folder = self._org_dir(org_id)
        return next((f for f in folder.iterdir() if f.name == name), None) if folder else None

    def _new_org_dir(self, org_id: str) -> Path:
        """Crée le dossier d'un modèle ; un nom qui sortirait du registre est refusé."""
        if not ORG_NAME.fullmatch(org_id):
            raise ValueError('Invalid model name')
        root = os.path.realpath(self.base_path)
        full = os.path.realpath(os.path.join(root, org_id))
        if not full.startswith(root + os.sep):
            raise ValueError('Invalid model name')
        os.makedirs(full, exist_ok=True)
        return Path(full)

    def save_model(self, org_id: str, model, metadata: dict, activate: bool = True) -> str:
        """Enregistre une version ; ``activate=False`` la garde sans remplacer le modèle actif
        (modèle refusé par la barrière de qualité)."""
        self._load_active_models()
        org_path = self._new_org_dir(org_id)
        
        version = datetime.now(timezone.utc).strftime('%Y%m%d%H%M%S')
        
        joblib.dump(model, org_path / f'model_v{version}.pkl')
        logger.info("Model saved: version %s", version)
        
        metadata['version'] = version
        metadata['created_at'] = datetime.now(timezone.utc).isoformat()
        with open(org_path / f'metadata_v{version}.json', 'w') as f:
            json.dump(metadata, f, indent=2)
        
        if activate:
            self.active_models[org_id] = {
                'version': version,
                'activated_at': datetime.now(timezone.utc).isoformat(),
                'metadata': metadata
            }
            self._save_registry()

        return version
    
    def load_model(self, org_id: str, version: str = None):
        version = version or self.get_active_model_version(org_id)
        if not version:
            raise ValueError(f"No active model for org {org_id}")
        model_path = self._existing(org_id, f'model_v{version}.pkl')
        if model_path is None:
            raise FileNotFoundError(f"Model not found: {org_id} {version}")
        
        return joblib.load(model_path)
    
    def load_metadata(self, org_id: str, version: str = None) -> dict:
        if version is None:
            version = self.get_active_model_version(org_id)
        
        metadata_path = self._existing(org_id, f'metadata_v{version}.json')
        if metadata_path is None:
            return {}
        
        with open(metadata_path, 'r') as f:
            return json.load(f)
    
    def get_active_model_version(self, org_id: str = 'default') -> Optional[str]:
        # Relu à chaque appel : plusieurs processus peuvent tourner, un seul a entraîné le modèle.
        self._load_active_models()
        return self.active_models.get(org_id, {}).get('version')
    
    def list_versions(self, org_id: str) -> List[dict]:
        org_path = self._org_dir(org_id)
        if org_path is None:
            return []
        
        versions = []
        for model_file in org_path.glob('model_v*.pkl'):
            version = model_file.stem.replace('model_v', '')
            metadata = self.load_metadata(org_id, version)
            versions.append({
                'version': version,
                'is_active': version == self.get_active_model_version(org_id),
                'created_at': metadata.get('created_at'),
                'metrics': metadata.get('metrics', {})
            })
        
        return sorted(versions, key=lambda x: x['version'], reverse=True)
    
    def rollback_to_version(self, org_id: str, version: str) -> dict:
        if self._existing(org_id, f'model_v{version}.pkl') is None:
            raise ValueError(f"Version {version} not found for org {org_id}")
        
        metadata = self.load_metadata(org_id, version)
        self._load_active_models()

        self.active_models[org_id] = {
            'version': version,
            'activated_at': datetime.now(timezone.utc).isoformat(),
            'metadata': metadata,
            'rollback': True
        }
        self._save_registry()
        
        logger.info(f"Rolled back to version {version} for org {org_id}")
        
        return {
            'status': 'success',
            'org_id': org_id,
            'version': version,
            'message': f'Successfully rolled back to version {version}'
        }
    
    def get_model_info(self, org_id: str) -> dict:
        active_version = self.get_active_model_version(org_id)
        if not active_version:
            return {
                'status': 'no_model',
                'message': f'No active model for org {org_id}'
            }
        
        metadata = self.load_metadata(org_id, active_version)
        
        return {
            'org_id': org_id,
            'version': active_version,
            'activated_at': self.active_models[org_id].get('activated_at'),
            'metrics': metadata.get('metrics', {}),
            'feature_names': metadata.get('feature_names', []),
            'feature_version': metadata.get('feature_version'),
            'class_counts': metadata.get('class_counts', {}),
            'training_data_size': metadata.get('training_data_size', 0)
        }
