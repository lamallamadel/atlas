#!/bin/bash
# Comptes de la pile stage (docker-compose.stage.yml), créés dans le realm « myrealm » une fois
# Keycloak démarré. Relançable sans risque : un compte existant garde son identifiant, ses rôles
# et son organisation sont remis, son mot de passe aussi.
#
#   atlas-service : client d'administration du backend (rôle realm-management/realm-admin)
#   superadmin    : équipe Atlas, SUPER_ADMIN + ADMIN (console /plateforme)
#   moderateur    : équipe Atlas, MODERATOR seul (vérifications, modération, annonces signalées)
#
# Les comptes de la plateforme sont rattachés à l'organisation DEMO-PLATFORM, comme les comptes
# de démonstration (frontend/src/app/pages/login/demo-accounts.ts).
set -euo pipefail

KCADM=/opt/keycloak/bin/kcadm.sh
SERVER="${KC_SERVER:-http://keycloak:8080}"
REALM="${KC_REALM:-myrealm}"
PLATFORM_ORG="${PLATFORM_ORG_ID:-DEMO-PLATFORM}"

echo "[keycloak-setup] Connexion à ${SERVER} (realm master)..."
for attempt in $(seq 1 30); do
    if "$KCADM" config credentials --server "$SERVER" --realm master \
        --user "$KC_ADMIN_USER" --password "$KC_ADMIN_PASSWORD" >/dev/null 2>&1; then
        break
    fi
    if [ "$attempt" -eq 30 ]; then
        echo "[keycloak-setup] Keycloak injoignable ou identifiants admin refusés." >&2
        exit 1
    fi
    sleep 5
done

# Le realm est importé au démarrage de Keycloak (--import-realm) : on attend qu'il existe.
for attempt in $(seq 1 30); do
    if "$KCADM" get "realms/${REALM}" --fields realm >/dev/null 2>&1; then
        break
    fi
    if [ "$attempt" -eq 30 ]; then
        echo "[keycloak-setup] Realm ${REALM} absent." >&2
        exit 1
    fi
    sleep 5
done

user_id() {
    "$KCADM" get users -r "$REALM" -q "username=$1" -q exact=true \
        --fields id --format csv --noquotes 2>/dev/null | head -n 1
}

# ensure_user <username> <password> <email> <firstName> <lastName> <orgId|-> <realm roles...>
ensure_user() {
    local username="$1" password="$2" email="$3" first="$4" last="$5" org="$6"
    shift 6

    local id
    id="$(user_id "$username")"
    if [ -z "$id" ]; then
        "$KCADM" create users -r "$REALM" -s "username=${username}" -s enabled=true >/dev/null
        id="$(user_id "$username")"
        echo "[keycloak-setup] Compte ${username} créé."
    else
        echo "[keycloak-setup] Compte ${username} déjà présent, mis à jour."
    fi

    local attrs=()
    if [ "$org" != "-" ]; then
        attrs=(-s "attributes.orgId=[\"${org}\"]")
    fi
    "$KCADM" update "users/${id}" -r "$REALM" \
        -s enabled=true -s emailVerified=true \
        -s "email=${email}" -s "firstName=${first}" -s "lastName=${last}" \
        -s 'requiredActions=[]' "${attrs[@]}"

    "$KCADM" set-password -r "$REALM" --userid "$id" --new-password "$password"

    local role
    for role in "$@"; do
        "$KCADM" add-roles -r "$REALM" --uid "$id" --rolename "$role"
    done
}

# Client d'administration du backend (keycloak.admin.*) : pas de rôle d'agence, seulement la
# gestion du realm.
ensure_user "$SERVICE_USER" "$SERVICE_PASSWORD" "service@atlas.stage" "Atlas" "Service" -
"$KCADM" add-roles -r "$REALM" --uusername "$SERVICE_USER" \
    --cclientid realm-management --rolename realm-admin

ensure_user superadmin "$SUPERADMIN_PASSWORD" "admin@atlas.stage" "Équipe" "Atlas" \
    "$PLATFORM_ORG" SUPER_ADMIN ADMIN

ensure_user moderateur "$MODERATOR_PASSWORD" "moderation@atlas.stage" "Modération" "Atlas" \
    "$PLATFORM_ORG" MODERATOR

echo "[keycloak-setup] Terminé."
