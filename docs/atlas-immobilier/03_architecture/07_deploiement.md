# Vue de déploiement

- Type : architecture (arc42 §7)
- Statut : en vigueur ; remplace `03_technique/14_repo_layout_deploiement.md` et la partie déploiement de `03_technique/17_runbook_dev_deploy_mvp.md` (archivés)
- Source de vérité : `infra/docker-compose.yml`, `infra/nginx.conf`, `.github/workflows/ci-cd.yml`, ADR 0007, 0010, 0011
- Dernière vérification : 2026-12-14

## Deux environnements, un serveur chacun

Décision du 2026-12-20 (remplace le seul environnement du 2026-12-14) : une **préprod**
(démonstration, essais, répétition des migrations) sur le serveur actuel, déployée à chaque push sur
`master`, et une **production** sur un VPS OVH en France, déployée à la main après accord. Chacune
tourne sur **un seul serveur** (ADR 0010), avec `docker compose` (`infra/docker-compose.yml`,
répertoire `/opt/atlas`). Procédure : `docs/ops/deploiement.md`. Le schéma ci-dessous vaut pour
chacun des deux serveurs.

```mermaid
flowchart LR
  internet((Internet)) --> cf[Cloudflare : DNS, proxy, HTTPS]
  cf -->|80, 443| nginx
  subgraph srv[Serveur : /opt/atlas, docker compose]
    nginx --> backend
    nginx --> keycloak
    backend --> postgres[(postgres)]
    backend --> redis[(redis)]
    backend --> brain
  end
  gha[GitHub Actions] -->|SSH : git pull, rsync backend.jar, build, up| srv
  gha -->|rsync : frontend/dist| srv
```

| Élément | Où | Remarque |
|---|---|---|
| Code | `/opt/atlas`, copie du dépôt (`git pull origin master`) | Le .jar du backend vient de GitHub Actions ; l'image du backend et le brain sont construits sur le serveur |
| Configuration et secrets | `infra/.env` sur le serveur, jamais dans le dépôt | Modèle : `infra/.env.example` |
| Frontend | `/opt/atlas/frontend/dist/frontend`, servi par Nginx | Construit par GitHub Actions, copié par rsync |
| Données | Volumes Docker de PostgreSQL, Elasticsearch, Redis | Sauvegardes : [sauvegardes-postgres.md](../../ops/sauvegardes-postgres.md) |
| Entrée | Nginx, seuls ports ouverts (80, 443) | Les adresses de Cloudflare sont reconnues pour lire la vraie adresse du client |

## Chaîne de livraison

Un seul pipeline : **GitHub Actions** (ADR 0011). GitLab CI et la copie vers GitLab sont retirés.

1. Une pull request lance les tests (backend, frontend, brain, ml-service, analyse de sécurité). Elle
   ne déploie **jamais**.
2. La fusion dans `master` lance les tests, puis les jobs Deploy Backend et Deploy Frontend.
3. Deploy Backend vérifie d'abord qu'aucune migration n'est en attente
   (`infra/scripts/migrate-postgres.sh check`). S'il en reste une, il s'arrête sans toucher au
   backend en service.
4. Les migrations se lancent à la main (ADR 0007), après une sauvegarde prise par le script.

Les workflows mobiles (Android, iOS) ne partent qu'à la main : l'application mobile est masquée au
lancement.

La procédure pas à pas est dans [docs/ops/deploiement.md](../../ops/deploiement.md).

## Limites connues

- **Point unique de défaillance** : une panne du serveur arrête tout (ADR 0010). Le délai de remise
  en service acceptable n'est pas encore fixé ([à compléter] au pilotage).
- **Pendant un déploiement du backend**, le service est coupé le temps du redémarrage (moins de
  2 minutes, contrôle de santé compris).
- **Secret `DEPLOY_SSH_KEY`** : à ajouter dans GitHub ; sans lui, aucun déploiement automatique.
