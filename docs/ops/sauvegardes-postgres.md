# Sauvegardes : base, photos et documents (serveur unique)

| Objectif | Valeur |
|---|---|
| Perte de données acceptable | [à compléter] (avec une sauvegarde par jour : jusqu'à 24 heures) |
| Délai de remise en service | [à compléter] |
| Copie hors du serveur | Obligatoire avant la première vraie agence (`BACKUP_RCLONE_REMOTE`) |

Ces objectifs sont à fixer au pilotage ; le [runbook](runbook.md) les reprend.

Les données des agences ne doivent pas dépendre d'un seul disque. Quatre scripts, à lancer sur le
serveur depuis la racine du dépôt :

| Script | Rôle |
|---|---|
| `infra/scripts/backup-postgres.sh [motif]` | `pg_dump -Fc` de la base, vérifié par `pg_restore --list`, gardé 14 jours en local, copié hors du serveur si `BACKUP_RCLONE_REMOTE` est défini |
| `infra/scripts/restore-test-postgres.sh [fichier]` | restaure une sauvegarde (la plus récente par défaut) dans un PostgreSQL jetable sans réseau, affiche la dernière migration Flyway et quelques comptes, puis supprime tout |
| `infra/scripts/backup-files.sh [motif]` | archive le volume `backend_storage` (photos, logos, documents), relue en entier, gardée 7 jours en local, copiée hors du serveur comme la base ; signale les fichiers que la base cite et qui manquent |
| `infra/scripts/restore-files.sh [fichier]` | essai : restaure l'archive (la plus récente par défaut) dans un conteneur jetable sans réseau et compte les fichiers |
| `infra/scripts/restore-files.sh --vers <conteneur> <fichier>` | remise en place : ajoute et remplace, ne supprime rien |

Aucun mot de passe n'est lu ni écrit : `pg_dump` se connecte par le socket local du conteneur.

## Mise en place

1. Choisir un stockage objet hors du serveur (S3, Backblaze B2, Scaleway, etc.), installer
   [rclone](https://rclone.org) sur le serveur et y déclarer ce stockage (`rclone config`).
   Les identifiants restent dans la configuration rclone du serveur, jamais dans le dépôt.
2. Sauvegarde quotidienne, par exemple à 3 h (heure du serveur), dans la crontab de l'utilisateur
   qui déploie :

   ```cron
   0 3 * * * cd /chemin/vers/atlas && { BACKUP_RCLONE_REMOTE=stockage:atlas-backups/postgres infra/scripts/backup-postgres.sh; BACKUP_RCLONE_REMOTE=stockage:atlas-backups/fichiers infra/scripts/backup-files.sh; } >> /var/log/atlas-backup.log 2>&1
   ```

   La base d'abord, les fichiers juste après : un fichier ajouté entre les deux est en trop, sans
   conséquence ; un fichier supprimé ou remplacé entre les deux n'est que dans l'archive de la veille. Chaque archive contient tous les fichiers : prévoir sur le serveur la place de
   7 archives (`BACKUP_FILES_RETENTION_DAYS`) et, sur le stockage distant, une règle qui efface les
   anciennes, car le script n'y supprime rien.

3. Avant chaque déploiement qui touche la base : `infra/scripts/backup-postgres.sh avant-deploiement`.
   Le brancher dans le job de déploiement relève de l'ADR 0007 (proposé) : il n'est pas fait ici.
4. Essai de restauration une fois par mois, et après tout changement de version de PostgreSQL :
   `infra/scripts/restore-test-postgres.sh` et `infra/scripts/restore-files.sh`. Une sauvegarde jamais restaurée n'est pas une
   sauvegarde.

## Restaurer pour de vrai

À faire application arrêtée, après une sauvegarde de l'état actuel (même abîmé) :

```bash
docker compose -f infra/docker-compose.yml stop backend
infra/scripts/backup-postgres.sh avant-restauration
docker exec -i postgres_db sh -c 'pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --clean --if-exists --no-owner' < /var/backups/atlas/atlas-AAAAMMJJTHHMMSSZ-quotidienne.dump
docker compose -f infra/docker-compose.yml up -d backend
```

Photos et documents, l'application peut rester en marche :

```bash
infra/scripts/restore-files.sh --vers backend_app /var/backups/atlas/atlas-fichiers-AAAAMMJJTHHMMSSZ-quotidienne.tar.gz
```

Si la base est restaurée aussi, remettre l'archive de la veille, puis celle du même jour : la première
rend les fichiers supprimés entre les deux sauvegardes de la nuit.

Pour une seule table, `pg_restore --table=<nom>` sur une base jetable, puis copie des lignes voulues.

## Ce que ces sauvegardes ne couvrent pas

- Modèles de contrat (`/app/contract-templates`) et versions de documents (`/app/uploads`) : ils sont
  encore écrits hors du volume, donc ni gardés à la recréation du conteneur ni sauvegardés.
- Stockage S3 (`storage.strategy`) : à protéger chez l'hébergeur (versions du bucket).
