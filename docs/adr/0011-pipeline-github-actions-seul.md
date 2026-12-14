# ADR 0011 : Un seul pipeline : GitHub Actions

## Status
Accepté (rétroactif). Décision prise pendant le développement, constatée dans le code et écrite le 2026-12-14 (vague 2 de la documentation).

## Contexte
Jusqu'au 2026-12-14, deux pipelines pouvaient déployer : GitHub Actions (`ci-cd.yml`) et GitLab CI (`.gitlab-ci.yml`), alimenté par une copie automatique du dépôt vers GitLab à chaque push sur `master`. Les jobs de déploiement GitHub partaient aussi sur les pull requests.

## Décision
Décision d'Adel du 2026-12-14 : **garder GitHub Actions seul**.
- `.gitlab-ci.yml` et le workflow de copie vers GitLab sont retirés.
- Les jobs Deploy Backend et Deploy Frontend ne partent que de `master` (push ou lancement manuel), jamais d'une pull request.
- Les workflows mobiles ne partent qu'à la main.

## Conséquences
- Une seule façon de livrer, un seul endroit où lire l'état d'un déploiement.
- Le secret `DEPLOY_SSH_KEY` doit être ajouté dans GitHub ; sans lui, aucun déploiement automatique.
- Le projet GitLab, s'il existe encore, n'est plus alimenté : à archiver par Adel.

## Références
`.github/workflows/ci-cd.yml`, `docs/ops/deploiement.md`, ADR 0007
