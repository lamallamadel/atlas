#!/usr/bin/env bash
# Photos et documents : essai de restauration, ou remise en place.
#
# Usage :
#   infra/scripts/restore-files.sh [fichier.tar.gz]            essai : restaure dans un conteneur
#                                                              jetable, compte, puis supprime tout
#   infra/scripts/restore-files.sh --vers <conteneur> <fichier.tar.gz>
#                                                              remet les fichiers dans le stockage
#                                                              de ce conteneur (backend_app)
#   Sans fichier : la sauvegarde la plus récente de BACKUP_DIR (défaut /var/backups/atlas).
#
# La remise en place ajoute et remplace ; elle ne supprime aucun fichier déjà présent.
set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-/var/backups/atlas}"
TOOL_IMAGE="postgres:16-alpine"
target=""
if [ "${1:-}" = "--vers" ]; then
    target="${2:-}"
    if [ -z "$target" ] || [ -z "${3:-}" ]; then
        echo "ERREUR : --vers demande le conteneur et le fichier." >&2
        exit 1
    fi
    shift 2
fi
file="${1:-$(ls -1t "$BACKUP_DIR"/atlas-fichiers-*.tar.gz 2>/dev/null | head -n 1 || true)}"
if [ -z "$file" ] || [ ! -f "$file" ]; then
    echo "ERREUR : aucune sauvegarde trouvée (dossier $BACKUP_DIR)." >&2
    exit 1
fi

# L'archive est lue en entier avant d'écrire quoi que ce soit.
expected="$(tar -tzf - < "$file" | { grep -vc '/$' || true; })"

if [ -n "$target" ]; then
    if ! docker inspect "$target" --format '{{range .Mounts}}{{println .Destination}}{{end}}' \
        | tr -d '\r' | grep -qx /app/storage; then
        echo "ERREUR : $target n'a pas de volume sur /app/storage." >&2
        exit 1
    fi
    echo "Remise en place de $file dans $target"
    docker run --rm -i --network none --volumes-from "$target" --entrypoint sh "$TOOL_IMAGE" \
        -c 'tar -xzf - -C /app/storage' < "$file"
    echo "$expected fichier(s) remis en place."
    exit 0
fi

echo "Essai de restauration de $file"
restored="$(docker run --rm -i --network none --entrypoint sh "$TOOL_IMAGE" \
    -c 'mkdir /essai && tar -xzf - -C /essai && find /essai ! -type d | wc -l' < "$file" | tr -d ' \r')"
if [ "$restored" != "$expected" ]; then
    echo "ERREUR : $restored fichier(s) restauré(s) sur $expected." >&2
    exit 1
fi
echo "Restauration réussie : $restored fichier(s). Le conteneur d'essai est supprimé."
