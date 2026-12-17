#!/bin/sh
# Premier démarrage de PostgreSQL (docker-compose.stage.yml) : base séparée pour Keycloak,
# à côté de la base d'Atlas. Exécuté une seule fois, quand le volume de données est vide.
set -eu

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<-EOSQL
    CREATE DATABASE ${KEYCLOAK_DB_NAME:-keycloak};
EOSQL
