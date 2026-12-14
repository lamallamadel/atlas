# Déploiement en production (serveur unique)

- Type : procédure d'exploitation
- Statut : en vigueur depuis le 2026-12-14
- Source de vérité : `.github/workflows/ci-cd.yml`, `infra/scripts/migrate-postgres.sh`, ADR 0007
- Dernière vérification : 2026-12-14

Un seul environnement (démo et production confondues), un seul serveur, un seul pipeline :
**GitHub Actions**. GitLab CI et la copie du dépôt vers GitLab sont retirés (décision du 2026-12-14).

## Ce qui déploie

| Job (`ci-cd.yml`) | Quand | Ce qu'il fait sur le serveur |
|---|---|---|
| Deploy Backend | push sur `master` ou lancement manuel sur `master`, tests backend verts | `git pull`, vérification des migrations, `docker compose build backend`, `docker compose up -d backend`, attente de l'état *healthy* (2 minutes) |
| Deploy Frontend | push sur `master` ou lancement manuel sur `master`, tests frontend verts | copie de `frontend/dist` par rsync, rechargement de Nginx |

Une pull request lance les tests, **jamais** un déploiement. Les workflows mobiles (Android, iOS) ne
partent plus qu'à la main : l'application mobile est masquée au lancement.

## Prérequis (à faire une fois, par Adel)

1. **Clé SSH de déploiement** : secret `DEPLOY_SSH_KEY` du dépôt GitHub (Settings → Secrets and
   variables → Actions), clé privée dont la clé publique est dans `~/.ssh/authorized_keys` de
   l'utilisateur de déploiement sur le serveur. Sans elle, les deux jobs échouent à l'étape SSH.
2. **`infra/.env` rempli sur le serveur** (mots de passe, émetteur OAuth2 ou mode simulé) : voir
   `infra/.env.example`.
3. **Sauvegardes** en place : voir [sauvegardes-postgres.md](sauvegardes-postgres.md).

## Déployer une version sans nouvelle migration

Fusionner dans `master`. Le job Deploy Backend vérifie qu'aucune migration n'est en attente, puis
reconstruit et redémarre le backend.

## Déployer une version avec une nouvelle migration (ADR 0007, option C)

Le backend ne migre pas la base lui-même. Si une migration est en attente, le job Deploy Backend
s'arrête **avant** de toucher au backend en service, avec le message « Migrations en attente ».
Alors, sur le serveur :

```bash
cd /opt/atlas
git pull origin master
infra/scripts/migrate-postgres.sh info      # lecture seule : ce qui va être appliqué
infra/scripts/migrate-postgres.sh migrate   # demande OUI, sauvegarde la base, migre
```

Puis relancer le job (Actions → CI/CD Pipeline → Run workflow, branche `master`).

Règles pour écrire une migration :

- elle doit fonctionner avec la version du backend encore en service (ajouter avant de retirer :
  une colonne n'est supprimée qu'une version après qu'elle n'est plus lue) ;
- numéro **au-dessus** de la dernière migration appliquée, jamais en dessous ;
- jamais de modification d'une migration déjà appliquée.

## Première utilisation du script

Avant la première migration à la main, lire l'historique de la base (lecture seule) et le comparer au
dépôt, comme le décrit l'ADR 0007 (`scripts/db/flyway_prod_check.py`). Depuis le passage à Spring
Boot 4, le backend ne lance plus Flyway au démarrage : des migrations récentes sont peut-être en
attente sur le serveur (déduit du code, non vérifié).

## Revenir en arrière

- **Code** : `git revert` du commit fautif sur `master`, qui redéploie la version précédente.
- **Base** : une migration ne s'annule pas toute seule. Restaurer la sauvegarde `avant-migration`
  prise par le script (voir [sauvegardes-postgres.md](sauvegardes-postgres.md)), ou écrire une
  migration corrective.
