# ml-service — modèle de conversion gagné / perdu

Service Flask qui entraîne et sert le modèle d'issue des dossiers d'Atlas. Il **ne lit pas la
base** : le backend lui fournit le jeu d'entraînement et les variables à prédire, définies une seule
fois côté Java (`learning/ConversionFeatures`).

## Ce que le modèle apprend

- **Exemples** : les dossiers clos (`dossier_outcome`), un par dossier ; cible 1 = gagné, 0 = perdu.
  Un dossier encore ouvert ou seulement « qualifié » n'est jamais un exemple.
- **Variables** : l'état du dossier à 72 h après son arrivée (premier contact, messages, rendez-vous,
  source, type de dossier, bien, photos). Ce qui se passe après l'horizon, y compris la clôture,
  n'entre pas dans les variables. Un dossier clos avant l'horizon est compté mais n'entraîne pas.
- **Portée** : un modèle commun à la plateforme (`org_id = platform`) ; le volume d'une agence ne
  suffit pas.
- **Seuil** : 300 exemples dont au moins 30 gagnés et 30 perdus (`ML_MIN_SAMPLES`,
  `ML_MIN_PER_CLASS`). En dessous, l'entraînement est refusé (`insufficient_data`).
- **Version des variables** (`v2-h72`) : stockée avec le modèle ; une prédiction envoyée avec une
  autre version est refusée (409) plutôt que calculée sur des colonnes décalées.

## API

| Méthode | Chemin | Rôle |
|---|---|---|
| GET | `/health` | état et version du modèle actif |
| POST | `/api/v1/model/train` | `{org_id, feature_version, samples: [{features, label}]}` |
| POST | `/api/v1/predict` | `{org_id, feature_version, features}` → probabilité, niveau (HIGH / MEDIUM / LOW relatif au taux de gain), principales variables |
| POST | `/api/v1/predict/batch` | `{org_id, feature_version, batch: [features]}` |
| GET | `/api/v1/model/info`, `/versions`, `/feature-importance` | `?org_id=platform` |
| POST | `/api/v1/model/rollback` | `{org_id, version}` |
| GET | `/metrics` | Prometheus |

Les variables sont alignées **par nom** : une variable absente vaut 0 (indicateur non présent), une
variable inconnue du modèle est ignorée et signalée dans `unknown_features`.

Métriques d'entraînement : précision, rappel, F1, AUC, **score de Brier** (fiabilité des
probabilités, 0,25 = pile ou face) et taux de gain de base.

## Lancer

```powershell
cd ml-service
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements-dev.txt
python -m pytest
python app.py   # http://localhost:5000
```

Pile complète (le service n'est pas exposé hors du réseau Docker, il n'a pas d'authentification) :

```powershell
cd infra
docker compose --profile ml up -d ml-service
```

Côté backend : `ML_SERVICE_URL` (défaut `http://localhost:5000`), `ML_TRAINING_ENABLED`
(défaut `false`), `ML_TRAINING_CRON` (mensuel). L'état de la donnée se lit sur
`GET /api/v1/admin/learning/data-quality` (super-administrateur) et dans Prometheus
(`atlas_learning_*`).
