#!/bin/bash
# Copie les données du Keycloak en service (base H2 dans le conteneur) vers le volume keycloak_data,
# à lancer UNE fois avant docker-compose.keycloak-atlas.yml, sinon tous les comptes sont perdus.
# Garde aussi une archive. Keycloak est arrêté pendant la copie puis relancé : rien n'est supprimé.
#
#   KEYCLOAK_CONTAINER (défaut keycloak_app), KEYCLOAK_VOLUME (défaut keycloak_data),
#   BACKUP_DIR (défaut : dossier courant)
set -euo pipefail

CONTAINER="${KEYCLOAK_CONTAINER:-keycloak_app}"
VOLUME="${KEYCLOAK_VOLUME:-keycloak_data}"
BACKUP_DIR="${BACKUP_DIR:-.}"
mkdir -p "$BACKUP_DIR"
IMAGE="$(docker inspect --format '{{.Config.Image}}' "$CONTAINER")"
ARCHIVE="${BACKUP_DIR}/keycloak-data-$(date +%Y%m%d-%H%M%S).tar"

if docker volume inspect "$VOLUME" >/dev/null 2>&1; then
    echo "Le volume ${VOLUME} existe déjà : rien n'est copié (il serait écrasé)." >&2
    exit 1
fi

echo "Arrêt de ${CONTAINER} (copie cohérente)."
docker stop "$CONTAINER" >/dev/null
trap 'docker start "$CONTAINER" >/dev/null && echo "${CONTAINER} relancé."' EXIT

docker cp "${CONTAINER}:/opt/keycloak/data" - >"$ARCHIVE"
# « grep -c » et non « -q » : il lit tout, tar n'est pas coupé (pipefail).
if ! tar -t <"$ARCHIVE" | grep -c 'data/h2/.*\.mv\.db$' >/dev/null; then
    echo "Pas de base H2 dans ${CONTAINER} : volume non créé, archive ${ARCHIVE} à examiner." >&2
    exit 1
fi

docker volume create "$VOLUME" >/dev/null
# « docker cp » écrit l'archive dans le volume par un conteneur jamais démarré (l'image n'a pas tar).
fill() {
    local tmp
    tmp="$(docker create -v "${VOLUME}:/opt/keycloak/data" "$IMAGE")"
    docker cp - "${tmp}:/opt/keycloak" <"$ARCHIVE" || { docker rm "$tmp" >/dev/null; return 1; }
    docker rm "$tmp" >/dev/null
    docker run --rm --user root --entrypoint /bin/bash -v "${VOLUME}:/opt/keycloak/data" "$IMAGE" \
        -c 'chown -R 1000:0 /opt/keycloak/data && ls /opt/keycloak/data/h2/*.mv.db' >/dev/null
}
if ! fill; then
    docker volume rm "$VOLUME" >/dev/null
    echo "Copie en échec, volume retiré." >&2
    exit 1
fi
echo "Données copiées dans ${VOLUME} ; archive : ${ARCHIVE} (contient les comptes, à protéger)."
