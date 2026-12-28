# ADR 0009 : Intelligence dans des services Python à part : brain et ml-service

## Status
Accepté (rétroactif). Décision prise pendant le développement, constatée dans le code et écrite le 2026-12-14 (vague 2 de la documentation).

## Contexte
Le scoring, la détection de doublons et de fraude, le rapprochement, la rédaction de documents et la lecture d'images s'appuient sur l'écosystème Python (modèles, bibliothèques de traitement du langage et d'images). Le backend Java doit rester disponible même si ces calculs sont lents ou en panne.

## Décision
- **brain** (FastAPI, `brain/`) : un seul service qui regroupe neuf routeurs (agent, document, doublons, fraude, rapprochement, négociation, proposition, scoring, vision). Protégé par une clé partagée (`BRAIN_API_KEY`), joignable seulement depuis le serveur. Modèle de langue : OpenAI (désactivé par défaut) ou Ollama local (profil `ai`).
- **ml-service** (retiré le 2026-12-28, remplacé par `brain/conversion/`, ADR 0014) : modèle de conversion (entraînement, prédiction, versions). Démarré seulement avec le profil `ml`.
- Le backend appelle ces services avec un délai maximal par service (`brain.*.timeout-seconds`) et continue sans eux s'ils ne répondent pas.

## Conséquences
- Deux langages à maintenir et deux pipelines de tests (`brain-ci.yml`, `ml-service-ci.yml`).
- Le brain demande beaucoup de mémoire (limite par défaut 4 Go) et met plusieurs minutes à charger ses modèles : à prendre en compte dans le dimensionnement du serveur unique.
- Aucune donnée personnelle ne part vers OpenAI tant que `OPENAI_ENABLED` est faux.

## Références
`infra/docker-compose.yml`, `brain/main.py`, `ml-service/app.py`, ADR 0006
