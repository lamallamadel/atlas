#!/usr/bin/env bash
# Essai de restauration : restaure une sauvegarde dans un PostgreSQL jetable, vérifie qu'on y lit
# les données, puis supprime tout. Ne touche jamais la base en service.
#
# Usage : infra/scripts/restore-test-postgres.sh [fichier.dump]
#   Sans argument : la sauvegarde la plus récente de BACKUP_DIR (défaut /var/backups/atlas).
set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-/var/backups/atlas}"
file="${1:-$(ls -1t "$BACKUP_DIR"/atlas-*.dump 2>/dev/null | head -n 1 || true)}"
if [ -z "$file" ] || [ ! -f "$file" ]; then
    echo "ERREUR : aucune sauvegarde trouvée (dossier $BACKUP_DIR)." >&2
    exit 1
fi

name="atlas-restore-test-$$"
cleanup() { docker rm -f "$name" > /dev/null 2>&1 || true; }
trap cleanup EXIT

echo "Essai de restauration de $file"
docker run -d --name "$name" --network none -e POSTGRES_PASSWORD=restore-test \
    -e POSTGRES_DB=atlas postgres:16-alpine > /dev/null

for _ in $(seq 1 30); do
    docker exec "$name" pg_isready -U postgres -d atlas > /dev/null 2>&1 && break
    sleep 2
done

docker exec -i "$name" pg_restore -U postgres -d atlas --no-owner --exit-on-error < "$file"

query() { docker exec "$name" psql -U postgres -d atlas -tAc "$1"; }
echo "Dernière migration Flyway : $(query "SELECT version || ' ' || description FROM flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1")"
echo "Agences            : $(query 'SELECT count(*) FROM organization')"
echo "Dossiers           : $(query 'SELECT count(*) FROM dossier')"
echo "Annonces           : $(query 'SELECT count(*) FROM annonce')"
echo "Restauration réussie. Le conteneur d'essai est supprimé."
