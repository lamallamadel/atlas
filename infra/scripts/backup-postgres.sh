#!/usr/bin/env bash
# Sauvegarde de la base PostgreSQL d'Atlas (serveur unique, infra/docker-compose.yml).
#
# Usage : infra/scripts/backup-postgres.sh [motif]
#   motif : texte ajouté au nom du fichier (p. ex. « avant-deploiement »), facultatif.
#
# Variables (toutes facultatives) :
#   PG_CONTAINER            conteneur PostgreSQL (défaut : postgres_db)
#   BACKUP_DIR              dossier local des sauvegardes (défaut : /var/backups/atlas)
#   BACKUP_RETENTION_DAYS   nombre de jours gardés en local (défaut : 14)
#   BACKUP_RCLONE_REMOTE    destination hors du serveur, au format rclone (p. ex.
#                           « s3-atlas:atlas-backups/postgres ») ; sans elle, la copie reste locale
#                           et le script le signale.
#
# Le fichier est au format personnalisé de pg_dump (-Fc) : compressé, restaurable avec
# pg_restore, table par table si besoin. Voir docs/ops/sauvegardes-postgres.md.
set -euo pipefail

PG_CONTAINER="${PG_CONTAINER:-postgres_db}"
BACKUP_DIR="${BACKUP_DIR:-/var/backups/atlas}"
BACKUP_RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-14}"
REASON="${1:-quotidienne}"
REASON="$(printf '%s' "$REASON" | tr -c 'A-Za-z0-9_-' '-')"

mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
file="$BACKUP_DIR/atlas-$stamp-$REASON.dump"
tmp="$file.partial"

echo "Sauvegarde de la base dans $file"
# Connexion locale dans le conteneur (socket Unix) : aucun mot de passe ne passe par ici.
docker exec "$PG_CONTAINER" sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc --no-owner' > "$tmp"

# Un fichier tronqué ou vide ne doit jamais passer pour une sauvegarde.
if ! docker exec -i "$PG_CONTAINER" pg_restore --list > /dev/null < "$tmp"; then
    rm -f "$tmp"
    echo "ERREUR : la sauvegarde est illisible par pg_restore, rien n'a été gardé." >&2
    exit 1
fi
mv "$tmp" "$file"
chmod 600 "$file"
echo "Sauvegarde vérifiée ($(du -h "$file" | cut -f1))."

if [ -n "${BACKUP_RCLONE_REMOTE:-}" ]; then
    rclone copy "$file" "$BACKUP_RCLONE_REMOTE"
    echo "Copie hors du serveur : $BACKUP_RCLONE_REMOTE"
else
    echo "ATTENTION : BACKUP_RCLONE_REMOTE n'est pas défini, la sauvegarde reste sur ce serveur." >&2
fi

find "$BACKUP_DIR" -name 'atlas-*.dump' -type f -mtime +"$BACKUP_RETENTION_DAYS" -print -delete
