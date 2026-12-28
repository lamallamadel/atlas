# ADR 0014 — Le modèle de conversion rejoint brain, ml-service est retiré

- Statut : **accepté**, appliqué le 2026-12-28 (retrait immédiat, voir la fin)
- Date : 2026-12-21
- Décideur : Adel
- Origine : spec SF-27 (amélioration de l'IA), décision D1

## Contexte

L'ADR 0009 a créé deux services Python : `brain` (FastAPI, neuf routeurs, clé `X-API-Key`, toujours démarré) et `ml-service` (Flask, modèle de conversion gagné / perdu, profil `ml`, sans authentification). En décembre 2026 :

- `ml-service` fait environ 690 lignes (`app.py`, `services/model_registry.py`, `training_service.py`, `prediction_service.py`) et un fichier de tests ;
- il n'a jamais entraîné de modèle : `ML_TRAINING_ENABLED` vaut `false` et le seuil de 300 dossiers clos n'est pas atteint ; le volume `ml_models` est vide ;
- ses dépendances divergent de `brain` (scikit-learn ≥ 1.6.0 non figé contre 1.5.2) et deux d'entre elles ne sont pas utilisées (APScheduler, python-dotenv) ;
- le backend l'appelle par `ml.service.url` dans `ConversionModelClient`, `ModelTrainingService` et `PredictiveLeadScoringService`, sans en-tête ;
- `ModelTrainingService` appelle `/api/v1/model/predict/no-show`, une route qui n'existe pas.

## Options

### Option A — Garder deux services
- Avantages : aucun travail.
- Inconvénients : deux piles web, deux CI, un service sans authentification, des versions de scikit-learn qui divergent.

### Option B — Fondre `ml-service` dans `brain` maintenant
- Avantages : rien à migrer ; un conteneur, une CI et une clé API pour toutes les routes ; une seule version de scikit-learn.
- Inconvénients : `brain` porte aussi l'entraînement (quelques minutes par mois) et demande un peu plus de mémoire.

### Option C — Fondre plus tard
- Inconvénients : les modèles entraînés entre-temps devront être relus avec la nouvelle pile.

## Décision

Option B, en janvier 2027 : un module `brain/conversion/` reprend le registre, l'entraînement et la prédiction, avec les mêmes routes (`/api/v1/model/*`, `/api/v1/predict*`), les mêmes corps et les mêmes codes, derrière la clé `X-API-Key`. La route `/api/v1/model/predict/no-show` y est ajoutée pour le modèle d'absences (SF-27, A17).

## Conséquences

- `brain` : nouveau module et tests (`brain/tests/test_conversion.py`), réglages `MODEL_PATH`, `ML_MIN_SAMPLES`, `ML_MIN_PER_CLASS`, `ML_MIN_AUC`, `ML_MIN_BRIER_SKILL`, `ML_N_JOBS` (2 par défaut) ; un entraînement à la fois ; `prometheus-client` ajouté.
- scikit-learn figé à la même version dans les deux services pendant la transition, pour que les fichiers du volume se relisent des deux côtés.
- `infra/docker-compose.yml` : volume `ml_models` monté dans `brain`, limite mémoire à revoir (4 → 5 Go), `ML_SERVICE_URL=http://brain:8000`.
- Backend : un seul client avec `X-API-Key` (propriété `ml.service.api-key`, par défaut la clé du brain).
- Retour arrière tant que le dossier `ml-service/` existe : remettre `ML_SERVICE_URL=http://ml-service:5000` et `docker compose --profile ml up -d ml-service`.
- Retrait 2 à 4 semaines après la bascule : dossier `ml-service/`, service compose et profil `ml`, `ml-service-ci.yml`.
- Documents à mettre à jour au moment du code : ADR 0009 (remplacé pour la partie ml-service), SF-10, `docs/ops/deploiement.md`, `CLAUDE.md`.

## Références

ADR 0006, ADR 0009, `docs/atlas-immobilier/02_fonctionnel/specs/SF-27_amelioration_ia.md`

## Mise en œuvre (2026-12-28)

Adel a choisi de supprimer `ml-service` tout de suite, sans période de transition : aucun modèle n'avait été entraîné et Atlas n'était en service nulle part. Le retour arrière et le retrait différé décrits plus haut ne s'appliquent donc pas ; le code reste dans l'historique git.
