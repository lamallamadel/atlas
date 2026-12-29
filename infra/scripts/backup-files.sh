#!/usr/bin/env bash
# Sauvegarde des photos et documents d'Atlas (stockage local du backend, volume backend_storage).
# La base a sa propre sauvegarde (backup-postgres.sh), à lancer juste avant celle-ci : un fichier
# ajouté entre les deux est en trop ; un fichier supprimé entre les deux est dans l'archive de la veille.
#
# Usage : infra/scripts/backup-files.sh [motif]
#
# Variables (toutes facultatives) :
#   APP_CONTAINER                 conteneur du backend, en marche ou arrêté (défaut : backend_app)
#   PG_CONTAINER                  conteneur PostgreSQL (défaut : postgres_db)
#   BACKUP_DIR                    dossier local des sauvegardes (défaut : /var/backups/atlas)
#   BACKUP_FILES_RETENTION_DAYS   nombre de jours gardés en local (défaut : 7)
#   BACKUP_RCLONE_REMOTE          destination hors du serveur, au format rclone
#
# Rien n'est écrit dans le stockage : il est monté en lecture seule dans un conteneur jetable.
# Voir docs/ops/sauvegardes-postgres.md.
set -euo pipefail

APP_CONTAINER="${APP_CONTAINER:-backend_app}"
PG_CONTAINER="${PG_CONTAINER:-postgres_db}"
BACKUP_DIR="${BACKUP_DIR:-/var/backups/atlas}"
BACKUP_FILES_RETENTION_DAYS="${BACKUP_FILES_RETENTION_DAYS:-7}"
TOOL_IMAGE="postgres:16-alpine" # déjà sur le serveur, contient tar et gzip
REASON="${1:-quotidienne}"
REASON="$(printf '%s' "$REASON" | tr -c 'A-Za-z0-9_-' '-')"

mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"

# Sans volume, --volumes-from ne donnerait rien, et l'archive serait vide sans qu'on le sache.
if ! docker inspect "$APP_CONTAINER" --format '{{range .Mounts}}{{println .Destination}}{{end}}' \
    | tr -d '\r' | grep -qx /app/storage; then
    echo "ERREUR : $APP_CONTAINER n'a pas de volume sur /app/storage, rien à sauvegarder." >&2
    exit 1
fi

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
file="$BACKUP_DIR/atlas-fichiers-$stamp-$REASON.tar.gz"
tmp="$file.partial"
listed="$(mktemp)"
known="$(mktemp)"
trap 'rm -f "$tmp" "$listed" "$known"' EXIT

# Fichiers cités par la base, lus avant l'archive (même raison que l'ordre des deux sauvegardes).
sql="SELECT storage_path FROM annonce_media WHERE storage_path IS NOT NULL
UNION SELECT storage_path FROM document WHERE storage_path IS NOT NULL
UNION SELECT storage_path FROM document_version WHERE storage_path IS NOT NULL
UNION SELECT storage_path FROM contract_template WHERE storage_path IS NOT NULL
UNION SELECT certificate_path FROM signature_request WHERE certificate_path IS NOT NULL
UNION SELECT logo_path FROM organization WHERE logo_path IS NOT NULL
UNION SELECT photo_path FROM user_profile WHERE photo_path IS NOT NULL"
db_read=1
docker exec "$PG_CONTAINER" sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -tAc "$1"' _ "$sql" \
    > "$known" 2> /dev/null || db_read=0

echo "Sauvegarde des photos et documents dans $file"
archive() {
    # pipefail dans le conteneur aussi : sinon l'échec de tar serait caché par la réussite de gzip.
    docker run --rm --network none --volumes-from "$APP_CONTAINER:ro" --entrypoint sh "$TOOL_IMAGE" \
        -c 'set -o pipefail; cd /app/storage && tar -cf - . | gzip -1' > "$tmp"
}
# Un fichier supprimé pendant la lecture fait échouer tar : un second essai suffit alors.
if ! archive && ! archive; then
    echo "ERREUR : lecture du stockage incomplète, rien n'a été gardé." >&2
    exit 1
fi

# Lecture complète : gzip contrôle chaque bloc, une archive tronquée ou abîmée est refusée.
if ! tar -tzf - < "$tmp" > "$listed"; then
    echo "ERREUR : l'archive est illisible, rien n'a été gardé." >&2
    exit 1
fi
mv "$tmp" "$file"
chmod 600 "$file"
count="$(grep -vc '/$' "$listed" || true)"
echo "Sauvegarde vérifiée : $count fichier(s), $(du -h "$file" | cut -f1)."

if [ "$db_read" = 0 ]; then
    echo "ATTENTION : base illisible, les fichiers attendus n'ont pas été comparés." >&2
else
    missing="$(tr -d '\r' < "$known" | sed '/^$/d; s#^\./##; s#^#./#' | sort -u \
        | comm -23 - <(sort -u "$listed") | wc -l | tr -d ' ')"
    if [ "$missing" != 0 ]; then
        echo "ATTENTION : $missing fichier(s) cité(s) par la base absent(s) du stockage." >&2
    fi
fi

if [ -n "${BACKUP_RCLONE_REMOTE:-}" ]; then
    rclone copy "$file" "$BACKUP_RCLONE_REMOTE"
    echo "Copie hors du serveur : $BACKUP_RCLONE_REMOTE"
else
    echo "ATTENTION : BACKUP_RCLONE_REMOTE n'est pas défini, la sauvegarde reste sur ce serveur." >&2
fi

find "$BACKUP_DIR" -name 'atlas-fichiers-*.tar.gz' -type f -mtime +"$BACKUP_FILES_RETENTION_DAYS" -print -delete
