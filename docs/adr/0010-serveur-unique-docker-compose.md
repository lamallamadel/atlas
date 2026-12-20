# ADR 0010 : Un seul serveur avec docker compose

## Status
Accepté (rétroactif), modifié le 2026-12-20 (deux environnements). Décision prise pendant le développement, constatée dans le code et écrite le 2026-12-14 (vague 2 de la documentation).

## Contexte
Avant les 50 premières agences (objectif à 12 mois après le lancement de mars 2027), le volume ne justifie ni Kubernetes ni plusieurs serveurs. Le dépôt contient pourtant des traces d'architectures plus lourdes (multi-région, Terraform) qui ne sont pas déployées.

## Décision
- Toute l'application tourne sur **un serveur**, avec `infra/docker-compose.yml` : Nginx, backend, PostgreSQL, Redis, Keycloak, brain, Elasticsearch et la pile de journaux, Prometheus et Grafana.
- Seul Nginx est exposé (80, 443), derrière Cloudflare ; tous les autres ports sont liés à `127.0.0.1`.
- ~~**Un seul environnement** sert de démonstration et de production (décision du 2026-12-14).~~ Remplacé le 2026-12-20 : **deux environnements**, chacun sur son serveur avec le même `docker compose`. La préprod (démonstration, essais, répétition des migrations) reste sur le serveur actuel et reçoit chaque push sur `master` ; la production part sur un VPS OVH en France (8 vCores, 24 Go), déployée à la main après accord. Voir `docs/ops/deploiement.md`.

## Conséquences
- Exploitation simple et peu coûteuse.
- Le serveur est un point unique de défaillance : sauvegardes hors du serveur obligatoires (`BACKUP_RCLONE_REMOTE`) et délai de remise en service à fixer.
- Les fichiers multi-région et Terraform ne décrivent pas l'existant : à archiver ou à marquer comme tels.

## Références
`03_architecture/07_deploiement.md`, `docs/ops/deploiement.md`, `docs/ops/sauvegardes-postgres.md`
