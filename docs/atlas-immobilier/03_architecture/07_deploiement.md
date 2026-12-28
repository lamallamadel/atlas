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

1. Une pull request lance les tests (backend, frontend, brain, analyse de sécurité). Elle
   ne déploie **jamais**.
2. La fusion dans `master` lance les tests, puis les jobs Deploy Backend et Deploy Frontend.
3. Deploy Backend vérifie d'abord qu'aucune migration n'est en attente
   (`infra/scripts/migrate-postgres.sh check`). S'il en reste une, il s'arrête sans toucher au
   backend en service.
4. Les migrations se lancent à la main (ADR 0007), après une sauvegarde prise par le script.

Les workflows mobiles (Android, iOS) ne partent qu'à la main : l'application mobile est masquée au
lancement.

La procédure pas à pas est dans [docs/ops/deploiement.md](../../ops/deploiement.md).

## Domaines propres des agences (SF-13)

Éteints par défaut. Une agence vise par un CNAME le nom réglé dans
`ATLAS_CUSTOM_DOMAINS_CNAME_TARGET` (vide : l'écran dit que le domaine propre n'est pas encore
ouvert). Le certificat dépend de `ATLAS_CUSTOM_DOMAINS_TLS_PROVIDER` :

- `cloudflare` : Cloudflare for SaaS sur la zone d'Atlas, la cible du CNAME déclarée comme origine
  de repli ; Atlas déclare chaque domaine vérifié (`ATLAS_CLOUDFLARE_ZONE_ID`,
  `ATLAS_CLOUDFLARE_API_TOKEN`, permission « SSL and Certificates : Edit ») et le retire avec lui.
  Rien ne change pour Nginx : le trafic arrive par Cloudflare comme celui d'Atlas.
- `on-demand` : un serveur web devant Nginx (Caddy, `on_demand_tls` avec `ask` vers
  `/api/v1/portal/domaines/tls`) émet les certificats ; il n'est pas dans `docker-compose.yml`.
- `none` (défaut) : aucun certificat.

Dans les deux premiers cas, le backend essaie chaque domaine vérifié en https toutes les 15 minutes
et ne l'affiche « Actif en https » qu'avec un certificat valide. Détails : spec SF-13, § 7.

## Limites connues

- **Point unique de défaillance** : une panne du serveur arrête tout (ADR 0010). Le délai de remise
  en service acceptable n'est pas encore fixé ([à compléter] au pilotage).
- **Pendant un déploiement du backend**, le service est coupé le temps du redémarrage (moins de
  2 minutes, contrôle de santé compris).
- **Secret `DEPLOY_SSH_KEY`** : à ajouter dans GitHub ; sans lui, aucun déploiement automatique.
