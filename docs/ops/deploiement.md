# Déploiement : préprod et production

- Type : procédure d'exploitation
- Statut : en vigueur depuis le 2026-12-20 (remplace la version « serveur unique » du 2026-12-14)
- Source de vérité : `.github/workflows/ci-cd.yml`, `infra/scripts/migrate-postgres.sh`, ADR 0007, ADR 0010
- Dernière vérification : 2026-12-20

> **Déploiement désactivé depuis le 2026-12-23** : Atlas n'est pas encore en service. Les deux jobs de
> déploiement sont sautés, même au lancement manuel, tant que la variable de dépôt `DEPLOY_ENABLED` ne
> vaut pas `true` (Settings → Secrets and variables → Actions → Variables). Avant de l'activer, faire
> les prérequis ci-dessous, dont le secret `DEPLOY_SSH_KEY`.

Deux environnements (décision du 2026-12-20), un seul pipeline : **GitHub Actions**.

| Environnement GitHub | Serveur | Sert à | Déployé |
|---|---|---|---|
| `preprod` | le serveur actuel (valeur par défaut du workflow tant que les variables ne sont pas posées) | démonstrations, essais des versions, répétition des migrations | automatiquement, à chaque push sur `master` |
| `production` | VPS OVH en France, à commander en janvier 2027 | agences clientes | à la main, après accord |

## Ce qui déploie

| Job (`ci-cd.yml`) | Quand | Ce qu'il fait sur le serveur |
|---|---|---|
| Deploy Backend | push sur `master` (préprod) ou lancement manuel sur `master` (cible choisie), tests backend verts | `git pull --ff-only`, vérification des migrations, copie du `backend.jar` **testé par le job Backend Tests**, `docker compose build backend`, `docker compose up -d backend`, attente de l'état *healthy* (2 minutes) |
| Deploy Frontend | mêmes règles, tests frontend verts | copie de `frontend/dist` par rsync, `git pull --ff-only`, rechargement de Nginx |

Une pull request lance les tests, **jamais** un déploiement. Les workflows mobiles (Android, iOS) ne
partent plus qu'à la main : l'application mobile est masquée au lancement.

Jusqu'au 2026-12-20, Deploy Backend reconstruisait l'image sur le serveur sans y envoyer le nouveau
`.jar` (`backend/target/` n'est pas dans git) : l'image reprenait l'ancien `.jar`, ou échouait s'il
n'y en avait pas. Le `.jar` qui a passé les tests est maintenant gardé comme artefact GitHub
(7 jours) et copié sur le serveur par rsync.

Brain n'est pas déployé par le pipeline : il se reconstruit à la main sur le
serveur (`docker compose build brain && docker compose up -d brain`) quand son dossier change.
Le backend et le brain de SF-27 vont ensemble : jouer les migrations V253 à V256, puis le backend, puis le brain.

## Photos et documents

Le backend les range dans `/app/storage`, volume Docker `backend_storage` depuis le 2026-12-28. Avant, ils
étaient dans le conteneur : au premier déploiement avec ce volume, les copier d'abord hors de l'ancien
conteneur (`docker cp backend_app:/app/storage ./storage-avant`), puis dans le nouveau. Il a sa propre
sauvegarde, `infra/scripts/backup-files.sh` : voir [sauvegardes-postgres.md](sauvegardes-postgres.md).

## Déployer en production

1. Fusionner dans `master` : la préprod se met à jour toute seule.
2. Vérifier la préprod (parcours de démonstration, journaux du backend).
3. Actions → CI/CD Pipeline → Run workflow, branche `master`, cible **production**.
4. GitHub attend l'accord prévu sur l'environnement `production` (voir prérequis 2), puis déploie la
   version en tête de `master`. Ne rien fusionner entre l'étape 2 et l'étape 3, sinon la production
   reçoit une version que la préprod n'a pas vue.

## Prérequis (à faire une fois, par Adel)

1. **Clé SSH de déploiement** : secret `DEPLOY_SSH_KEY` (Settings → Secrets and variables → Actions),
   clé privée dont la clé publique est dans `~/.ssh/authorized_keys` de l'utilisateur de déploiement
   sur chaque serveur. Un secret du dépôt sert aux deux environnements ; un secret du même nom posé
   sur un environnement le remplace pour celui-ci. Sans clé, le job s'arrête avec un message clair.
2. **Environnements GitHub** (Settings → Environments). Le premier lancement crée `preprod` et
   `production` s'ils n'existent pas. Sur `production`, cocher *Required reviewers* (vous) et
   limiter les branches à `master`.
3. **Variables par environnement** :
   - `DEPLOY_HOST` : adresse du serveur. Obligatoire pour `production` ; pour `preprod`, le serveur
     actuel est pris par défaut.
   - `DEPLOY_USER` : utilisateur SSH (`lamal` par défaut en préprod).
   - `DEPLOY_PATH` : dossier du dépôt sur le serveur (`/opt/atlas` par défaut).
   - `DEPLOY_KNOWN_HOSTS` (conseillé) : la ligne `known_hosts` du serveur (`ssh-keyscan -H <adresse>`
     lancé une fois depuis votre poste et vérifié). Sans elle, l'empreinte est lue au vol à chaque
     déploiement.
4. **`infra/.env` rempli sur chaque serveur** (mots de passe, émetteur OAuth2 ou mode simulé) : voir
   `infra/.env.example`. La préprod a ses propres mots de passe.
5. **Sauvegardes** en place sur la production : voir [sauvegardes-postgres.md](sauvegardes-postgres.md).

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

Puis relancer le job (Actions → CI/CD Pipeline → Run workflow, branche `master`, même cible).
Toujours répéter une migration en préprod avant de la lancer en production.

Le script joue `db/migration` **et** `db/migration-postgres` (verrous des factures émises, index).
Sur une base déjà migrée sans le second dossier, `info` le montre et `migrate` refuse : voir la note
du 2026-12-26 de l'ADR 0007.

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
