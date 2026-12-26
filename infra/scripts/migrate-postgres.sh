#!/usr/bin/env bash
# Migrations Flyway de la base PostgreSQL d'Atlas, lancées à la main (ADR 0007, option C).
#
# Le backend ne migre pas la base à son démarrage : le jar n'embarque pas le module
# spring-boot-flyway (Spring Boot 4), et c'est voulu. Les migrations passent par ce script, sur le
# serveur, depuis le dépôt à jour (/opt/atlas), avant le déploiement du backend qui en a besoin.
#
# Usage : infra/scripts/migrate-postgres.sh info|check|migrate
#   info     état de chaque migration (appliquée, en attente, en échec, ignorée), lecture seule
#   check    lecture seule ; code retour 3 s'il reste une migration en attente ou en échec
#            (le déploiement GitHub s'arrête alors avant de toucher au backend en service)
#   migrate  montre l'état, demande confirmation, sauvegarde la base (backup-postgres.sh), puis
#            applique les migrations en attente
#
# Variables (toutes facultatives) :
#   PG_CONTAINER     conteneur PostgreSQL (défaut : postgres_db)
#   FLYWAY_IMAGE     image Docker de Flyway (défaut : flyway/flyway:11, la version majeure
#                    utilisée par Spring Boot 4.0)
#   MIGRATION_DIRS   dossiers de backend/src/main/resources à jouer (défaut : « db/migration
#                    db/migration-postgres », comme les profils prod et staging). Le second porte
#                    les verrous des factures émises et des index : ne pas l'omettre, Flyway refuse
#                    ensuite de le rattraper (numéros dépassés). Voir ADR 0007.
#   MIGRATE_YES=1    ne demande pas de confirmation (à éviter)
#
# Le mot de passe de la base est lu dans le conteneur PostgreSQL et passé à Flyway par
# l'environnement : il n'apparaît ni dans la ligne de commande ni dans la sortie.
set -euo pipefail

ACTION="${1:-}"
case "$ACTION" in
    info|check|migrate) ;;
    *) echo "Usage : $0 info|check|migrate" >&2; exit 2 ;;
esac

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_DIR="$(cd "$SCRIPT_DIR/../.." && pwd)"
RESOURCES="$REPO_DIR/backend/src/main/resources"
PG_CONTAINER="${PG_CONTAINER:-postgres_db}"
FLYWAY_IMAGE="${FLYWAY_IMAGE:-flyway/flyway:11}"
MIGRATION_DIRS="${MIGRATION_DIRS:-db/migration db/migration-postgres}"

if ! docker inspect -f '{{.State.Running}}' "$PG_CONTAINER" 2>/dev/null | grep -q true; then
    echo "ERREUR : le conteneur $PG_CONTAINER ne tourne pas." >&2
    exit 1
fi

pg_env() { docker exec "$PG_CONTAINER" printenv "$1"; }
DB_NAME="$(pg_env POSTGRES_DB)"
export FLYWAY_USER FLYWAY_PASSWORD
FLYWAY_USER="$(pg_env POSTGRES_USER)"
FLYWAY_PASSWORD="$(pg_env POSTGRES_PASSWORD)"

mounts=()
locations=()
for dir in $MIGRATION_DIRS; do
    if [ ! -d "$RESOURCES/$dir" ]; then
        echo "ERREUR : dossier de migrations introuvable : $RESOURCES/$dir" >&2
        exit 1
    fi
    name="$(printf '%s' "$dir" | tr '/' '_')"
    mounts+=(-v "$RESOURCES/$dir:/flyway/sql/$name:ro")
    locations+=("filesystem:/flyway/sql/$name")
done
LOCATIONS="$(IFS=,; printf '%s' "${locations[*]}")"

# Même réglage que application.yml (spring.flyway.*), pour que l'historique reste cohérent.
flyway() {
    docker run --rm --network "container:$PG_CONTAINER" \
        -e FLYWAY_USER -e FLYWAY_PASSWORD \
        "${mounts[@]}" \
        "$FLYWAY_IMAGE" \
        -url="jdbc:postgresql://localhost:5432/$DB_NAME" \
        -locations="$LOCATIONS" \
        -placeholders.json_type=JSONB \
        -baselineOnMigrate=true \
        "$@"
}

# Nombre de migrations en attente ou en échec ; arrête le script si Flyway ne répond pas, pour
# qu'une base injoignable ne passe jamais pour une base à jour.
blocking_count() {
    local out
    if ! out="$(flyway info -outputType=json 2>&1)"; then
        echo "ERREUR : Flyway n'a pas pu lire l'historique de la base :" >&2
        printf '%s\n' "$out" | tail -20 >&2
        exit 1
    fi
    printf '%s\n' "$out" | grep -Eio '"state" *: *"(pending|failed)"' | wc -l | tr -d ' ' || true
}

case "$ACTION" in
    info)
        flyway info
        ;;
    check)
        count="$(blocking_count)"
        if [ "$count" != "0" ]; then
            echo "Migrations en attente ou en échec : $count. Lancez sur le serveur :" >&2
            echo "  infra/scripts/migrate-postgres.sh migrate" >&2
            echo "puis relancez le déploiement." >&2
            exit 3
        fi
        echo "Aucune migration en attente."
        ;;
    migrate)
        flyway info
        if [ "${MIGRATE_YES:-}" != "1" ]; then
            printf 'Appliquer les migrations en attente sur la base %s ? Tapez OUI : ' "$DB_NAME"
            read -r answer
            [ "$answer" = "OUI" ] || { echo "Rien n'a été fait."; exit 1; }
        fi
        "$SCRIPT_DIR/backup-postgres.sh" avant-migration
        flyway migrate
        flyway info
        ;;
esac
