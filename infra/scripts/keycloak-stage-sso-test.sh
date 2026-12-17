#!/bin/bash
# Pile stage seulement : faux « Google » pour essayer la connexion par fournisseur externe sans
# identifiants réels (docs/PLAN_AUTH_ONBOARDING.md, phase 2, § 3.5). Un second realm
# « atlas-sso-test » du même Keycloak joue le fournisseur ; keycloak-realm-hardening.sh le branche
# sur « myrealm » sous l'alias « test-sso » (bouton « Fournisseur de test »).
#
# Comptes du fournisseur (mot de passe « sso-test-2026 ») :
#   sso-manager   e-mail du compte « manager » d'Atlas : liaison après son mot de passe Atlas
#   sso-admin     e-mail de « superadmin » : refusé (équipe Atlas)
#   sso-inconnu   e-mail sans compte Atlas : refusé, aucun compte créé
#
# Variables : KC_SERVER, KC_ADMIN_USER, KC_ADMIN_PASSWORD, IDP_TEST_CLIENT_SECRET,
#             KC_PUBLIC_URL (adresse de Keycloak vue du navigateur, ex. http://localhost:8081)
set -euo pipefail

KCADM=/opt/keycloak/bin/kcadm.sh
SERVER="${KC_SERVER:-http://keycloak:8080}"
PUBLIC="${KC_PUBLIC_URL:-http://localhost:8081}"
TEST_REALM=atlas-sso-test
TARGET_REALM="${KC_REALM:-myrealm}"
PASSWORD="sso-test-2026"

log() { echo "[keycloak-sso-test] $*"; }

"$KCADM" config credentials --server "$SERVER" --realm master \
    --user "$KC_ADMIN_USER" --password "$KC_ADMIN_PASSWORD" >/dev/null

if ! "$KCADM" get "realms/${TEST_REALM}" >/dev/null 2>&1; then
    log "Realm ${TEST_REALM} créé."
    "$KCADM" create realms -s "realm=${TEST_REALM}" -s enabled=true \
        -s "displayName=Fournisseur de test (stage)" >/dev/null
fi

if [ -z "$("$KCADM" get clients -r "$TEST_REALM" -q clientId=atlas-broker --fields id --format csv --noquotes)" ]; then
    log "Client atlas-broker créé."
    "$KCADM" create clients -r "$TEST_REALM" -s clientId=atlas-broker -s enabled=true \
        -s publicClient=false -s "secret=${IDP_TEST_CLIENT_SECRET}" \
        -s standardFlowEnabled=true -s directAccessGrantsEnabled=false \
        -s "redirectUris=[\"${PUBLIC}/realms/${TARGET_REALM}/broker/test-sso/endpoint\"]" >/dev/null
fi

account() {
    local username="$1" email="$2" first="$3" id
    id="$("$KCADM" get users -r "$TEST_REALM" -q "username=${username}" -q exact=true \
        --fields id --format csv --noquotes)"
    if [ -z "$id" ]; then
        "$KCADM" create users -r "$TEST_REALM" -s "username=${username}" -s enabled=true \
            -s "email=${email}" -s emailVerified=true -s "firstName=${first}" -s lastName=SSO >/dev/null
        id="$("$KCADM" get users -r "$TEST_REALM" -q "username=${username}" -q exact=true \
            --fields id --format csv --noquotes)"
        "$KCADM" set-password -r "$TEST_REALM" --userid "$id" --new-password "$PASSWORD"
        log "Compte ${username} (${email}) créé."
    fi
}

email_of() {
    "$KCADM" get users -r "$TARGET_REALM" -q "username=$1" -q exact=true \
        --fields email --format csv --noquotes
}

account sso-manager "$(email_of manager)" Manager
account sso-admin "$(email_of superadmin)" Admin
account sso-inconnu "inconnu@sso.test" Inconnu
