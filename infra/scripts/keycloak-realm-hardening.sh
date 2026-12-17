#!/bin/bash
# Réglages de sécurité du realm (docs/PLAN_AUTH_ONBOARDING.md, phase 1), appliqués par l'admin API
# de Keycloak (kcadm). Relançable : chaque réglage est posé à sa valeur cible, les flux et le client
# de test ne sont créés que s'ils manquent.
#
# Lancé par keycloak-setup dans docker-compose.stage.yml. Pour un autre environnement : à lancer
# dans l'image Keycloak (kcadm.sh), après lecture de l'export du realm visé (plan, § 7).
#
# Variables :
#   KC_SERVER, KC_ADMIN_USER, KC_ADMIN_PASSWORD   connexion admin (realm master)
#   KC_REALM            realm visé (défaut : myrealm)
#   APP_URLS            origines de l'application, séparées par des espaces
#                       (ex. « https://afroware.app » ; stage : « http://localhost:4200 http://localhost »)
#   CREATE_TEST_CLIENT  1 : client « atlas-tests » (password grant) pour les scripts et les tests ;
#                       jamais en production
#   SMTP_HOST, SMTP_PORT, SMTP_FROM, SMTP_USER, SMTP_PASSWORD, SMTP_STARTTLS, SMTP_SSL
#                       envoi des e-mails (invitations, mot de passe oublié) ; rien n'est changé si
#                       SMTP_HOST est vide
#   USER_PROFILE_FILE   profil utilisateur du realm (défaut : /opt/atlas/user-profile.json, copie de
#                       infra/keycloak/user-profile.json) ; ignoré s'il est absent
set -euo pipefail

KCADM=/opt/keycloak/bin/kcadm.sh
SERVER="${KC_SERVER:-http://keycloak:8080}"
REALM="${KC_REALM:-myrealm}"
CLIENT_ID="atlas-frontend"
TEST_CLIENT_ID="atlas-tests"
FLOW="atlas browser"
PLATFORM_ROLES=(SUPER_ADMIN MODERATOR)
AGENCY_ROLES=(ADMIN MANAGER AGENT PRO OWNER SUPER_ADMIN MODERATOR)

log() { echo "[keycloak-hardening] $*"; }

if [ -z "${APP_URLS:-}" ]; then
    echo "[keycloak-hardening] APP_URLS manquant (origines de l'application)." >&2
    exit 1
fi

"$KCADM" config credentials --server "$SERVER" --realm master \
    --user "$KC_ADMIN_USER" --password "$KC_ADMIN_PASSWORD" >/dev/null

# ---------------------------------------------------------------- realm : jetons et sessions
log "Durées, rotation des jetons, protection contre les essais répétés."
"$KCADM" update "realms/${REALM}" \
    -s accessTokenLifespan=300 \
    -s ssoSessionIdleTimeout=1800 \
    -s ssoSessionMaxLifespan=36000 \
    -s rememberMe=false \
    -s revokeRefreshToken=true \
    -s refreshTokenMaxReuse=0 \
    -s bruteForceProtected=true \
    -s failureFactor=5 \
    -s permanentLockout=false \
    -s waitIncrementSeconds=60 \
    -s maxFailureWaitSeconds=900 \
    -s maxDeltaTimeSeconds=43200 \
    -s 'passwordPolicy="length(10) and notUsername and notEmail and passwordHistory(3)"' \
    -s actionTokenGeneratedByAdminLifespan=259200 \
    -s registrationAllowed=false \
    -s resetPasswordAllowed=true \
    -s internationalizationEnabled=true \
    -s 'supportedLocales=["fr","ar","en"]' \
    -s defaultLocale=fr

# ---------------------------------------------------------------- événements
log "Événements de connexion et d'administration (30 jours)."
"$KCADM" update events/config -r "$REALM" \
    -s eventsEnabled=true \
    -s eventsExpiration=2592000 \
    -s adminEventsEnabled=true \
    -s adminEventsDetailsEnabled=false \
    -s 'eventsListeners=["jboss-logging"]' \
    -s 'enabledEventTypes=["LOGIN","LOGIN_ERROR","CODE_TO_TOKEN","CODE_TO_TOKEN_ERROR","REFRESH_TOKEN","REFRESH_TOKEN_ERROR","LOGOUT","LOGOUT_ERROR","UPDATE_PASSWORD","VERIFY_EMAIL","EXECUTE_ACTIONS","EXECUTE_ACTIONS_ERROR","UPDATE_TOTP","REMOVE_TOTP","RESET_PASSWORD","RESET_PASSWORD_ERROR","IDENTITY_PROVIDER_LINK_ACCOUNT","IDENTITY_PROVIDER_FIRST_LOGIN"]'

# ---------------------------------------------------------------- SMTP
if [ -n "${SMTP_HOST:-}" ]; then
    log "Envoi des e-mails par ${SMTP_HOST}:${SMTP_PORT:-587}."
    smtp=(-s "smtpServer.host=${SMTP_HOST}" -s "smtpServer.port=${SMTP_PORT:-587}"
        -s "smtpServer.from=${SMTP_FROM:-no-reply@afroware.app}" -s "smtpServer.fromDisplayName=Atlas"
        -s "smtpServer.starttls=${SMTP_STARTTLS:-true}" -s "smtpServer.ssl=${SMTP_SSL:-false}")
    if [ -n "${SMTP_USER:-}" ]; then
        smtp+=(-s smtpServer.auth=true -s "smtpServer.user=${SMTP_USER}"
            -s "smtpServer.password=${SMTP_PASSWORD:-}")
    else
        smtp+=(-s smtpServer.auth=false)
    fi
    "$KCADM" update "realms/${REALM}" "${smtp[@]}"
else
    log "SMTP_HOST vide : réglage SMTP du realm inchangé."
fi

# ---------------------------------------------------------------- client de l'application
client_uuid() {
    "$KCADM" get clients -r "$REALM" -q "clientId=$1" --fields id --format csv --noquotes | head -n 1
}

app_id="$(client_uuid "$CLIENT_ID")"
if [ -z "$app_id" ]; then
    echo "[keycloak-hardening] Client ${CLIENT_ID} absent du realm ${REALM}." >&2
    exit 1
fi

redirects=()
origins=()
logout_uris=()
for url in $APP_URLS; do
    url="${url%/}"
    redirects+=("\"${url}/auth/callback\"")
    origins+=("\"${url}\"")
    logout_uris+=("${url}/login")
done
join() { local IFS="$1"; shift; printf '%s' "$*"; }
redirect_json="[$(join , "${redirects[@]}")]"
origin_json="[$(join , "${origins[@]}")]"
# Keycloak sépare les adresses de retour après déconnexion par « ## ».
logout_attr="$(printf '%s##' "${logout_uris[@]}")"
logout_attr="${logout_attr%##}"

log "Client ${CLIENT_ID} : code + PKCE S256 seulement, adresses exactes (${APP_URLS})."
"$KCADM" update "clients/${app_id}" -r "$REALM" \
    -s publicClient=true \
    -s standardFlowEnabled=true \
    -s implicitFlowEnabled=false \
    -s directAccessGrantsEnabled=false \
    -s serviceAccountsEnabled=false \
    -s frontchannelLogout=true \
    -s fullScopeAllowed=false \
    -s "redirectUris=${redirect_json}" \
    -s "webOrigins=${origin_json}" \
    -s 'attributes."pkce.code.challenge.method"=S256' \
    -s "attributes.\"post.logout.redirect.uris\"=${logout_attr}"

# Profil utilisateur (Keycloak 24) : l'e-mail n'est pas obligatoire. Un propriétaire s'inscrit avec
# son téléphone, l'e-mail est facultatif (plan, décision 4) ; obligatoire, Keycloak bloquerait sa
# connexion (« Account is not fully set up ») ou lui imposerait un e-mail.
PROFILE_FILE="${USER_PROFILE_FILE:-/opt/atlas/user-profile.json}"
if [ -f "$PROFILE_FILE" ]; then
    log "Profil utilisateur : e-mail facultatif."
    "$KCADM" update users/profile -r "$REALM" -f "$PROFILE_FILE" >/dev/null
fi

# OWNER est créé par le backend à la première inscription d'un propriétaire : sans lui ici, il
# manquerait à la liste des rôles autorisés dans le jeton.
if ! "$KCADM" get roles/OWNER -r "$REALM" >/dev/null 2>&1; then
    log "Rôle OWNER créé."
    "$KCADM" create roles -r "$REALM" -s name=OWNER \
        -s "description=Propriétaire particulier : son espace seulement" >/dev/null
fi

# fullScopeAllowed=false : seuls les rôles d'Atlas entrent dans le jeton (ni default-roles,
# ni offline_access, ni rôles du compte).
roles_file="$(mktemp)"
first=1
printf '[' > "$roles_file"
for role in "${AGENCY_ROLES[@]}"; do
    if rep="$("$KCADM" get "roles/${role}" -r "$REALM" 2>/dev/null)"; then
        [ $first -eq 1 ] || printf ',' >> "$roles_file"
        printf '%s' "$rep" >> "$roles_file"
        first=0
    else
        log "Rôle ${role} absent, ignoré."
    fi
done
printf ']' >> "$roles_file"
"$KCADM" create "clients/${app_id}/scope-mappings/realm" -r "$REALM" -f "$roles_file" >/dev/null
rm -f "$roles_file"

# ---------------------------------------------------------------- client de test
if [ "${CREATE_TEST_CLIENT:-0}" = "1" ]; then
    if [ -z "$(client_uuid "$TEST_CLIENT_ID")" ]; then
        log "Client ${TEST_CLIENT_ID} (password grant, tests seulement) créé."
        "$KCADM" create clients -r "$REALM" \
            -s "clientId=${TEST_CLIENT_ID}" -s enabled=true -s publicClient=true \
            -s standardFlowEnabled=false -s directAccessGrantsEnabled=true \
            -s fullScopeAllowed=true >/dev/null
        test_id="$(client_uuid "$TEST_CLIENT_ID")"
        "$KCADM" create "clients/${test_id}/protocol-mappers/models" -r "$REALM" \
            -s name=org_id -s protocol=openid-connect \
            -s protocolMapper=oidc-usermodel-attribute-mapper \
            -s 'config."user.attribute"=orgId' -s 'config."claim.name"=org_id' \
            -s 'config."jsonType.label"=String' -s 'config."access.token.claim"=true' \
            -s 'config."id.token.claim"=true' -s 'config."userinfo.token.claim"=true' >/dev/null
    fi
fi

# ---------------------------------------------------------------- double authentification
# Copie du flux « browser » :
#   - l'OTP facultatif d'origine (demandé à qui l'a configuré) ne vaut plus pour l'équipe Atlas ;
#   - deux sous-flux l'imposent à SUPER_ADMIN et MODERATOR (le formulaire OTP ajoute l'action
#     CONFIGURE_TOTP à qui n'en a pas encore).
enc() { printf '%s' "$1" | sed 's/ /%20/g'; }

flow_exists() {
    "$KCADM" get authentication/flows -r "$REALM" --fields alias --format csv --noquotes \
        | grep -Fxq "$1"
}

# id de l'exécution (ou du sous-flux) <nom affiché> dans le flux <alias>
execution_id() {
    "$KCADM" get "authentication/flows/$(enc "$1")/executions" -r "$REALM" \
        --fields id,displayName --format csv --noquotes \
        | while IFS=, read -r id name; do
            if [ "$name" = "$2" ]; then
                printf '%s\n' "$id"
                break
            fi
        done
}

set_requirement() {
    "$KCADM" update "authentication/flows/$(enc "$1")/executions" -r "$REALM" \
        -b "{\"id\":\"$2\",\"requirement\":\"$3\"}"
}

add_execution() {
    "$KCADM" create "authentication/flows/$(enc "$1")/executions/execution" -r "$REALM" \
        -s "provider=$2" -i
}

# condition de rôle (negate=true : « n'a pas ce rôle ») dans le sous-flux <alias>
add_role_condition() {
    local flow="$1" role="$2" negate="$3" id
    id="$(add_execution "$flow" conditional-user-role)"
    set_requirement "$flow" "$id" REQUIRED
    "$KCADM" create "authentication/executions/${id}/config" -r "$REALM" \
        -s "alias=${flow} - $([ "$negate" = true ] && echo 'sans ')${role}" \
        -s "config.condUserRole=${role}" -s "config.negate=${negate}" >/dev/null
}

add_subflow() {
    "$KCADM" create "authentication/flows/$(enc "$1")/executions/flow" -r "$REALM" \
        -s "alias=$2" -s type=basic-flow -s provider=registration-page-form \
        -s "description=$3" >/dev/null
    set_requirement "$1" "$(execution_id "$1" "$2")" CONDITIONAL
}

if flow_exists "$FLOW"; then
    log "Flux « ${FLOW} » déjà présent."
else
    log "Flux « ${FLOW} » : OTP imposé à l'équipe Atlas, facultatif pour les autres."
    "$KCADM" create authentication/flows/browser/copy -r "$REALM" -s "newName=${FLOW}" >/dev/null
    forms="${FLOW} forms"
    optional_otp="${FLOW} Browser - Conditional OTP"

    for role in "${PLATFORM_ROLES[@]}"; do
        add_role_condition "$optional_otp" "$role" true
    done

    admin_flow="${FLOW} OTP equipe super-admin"
    add_subflow "$forms" "$admin_flow" "OTP obligatoire pour SUPER_ADMIN"
    add_role_condition "$admin_flow" SUPER_ADMIN false
    set_requirement "$admin_flow" "$(add_execution "$admin_flow" auth-otp-form)" REQUIRED

    moderator_flow="${FLOW} OTP equipe moderation"
    add_subflow "$forms" "$moderator_flow" "OTP obligatoire pour MODERATOR (hors SUPER_ADMIN)"
    add_role_condition "$moderator_flow" MODERATOR false
    add_role_condition "$moderator_flow" SUPER_ADMIN true
    set_requirement "$moderator_flow" "$(add_execution "$moderator_flow" auth-otp-form)" REQUIRED
fi
"$KCADM" update "realms/${REALM}" -s "browserFlow=${FLOW}"

log "Terminé."
