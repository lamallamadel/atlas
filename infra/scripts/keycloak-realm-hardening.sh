#!/bin/bash
# Réglages de sécurité du realm (docs/PLAN_AUTH_ONBOARDING.md, phase 1), appliqués par l'admin API
# de Keycloak (kcadm). Relançable : chaque réglage est posé à sa valeur cible, les flux et le client
# de test ne sont créés que s'ils manquent.
#
# Lancé par keycloak-setup dans docker-compose.stage.yml. Pour un autre environnement : à lancer
# dans l'image Keycloak (kcadm.sh), après lecture de l'export du realm visé (plan, § 7).
#
# Le thème « atlas » (infra/keycloak-atlas/themes/atlas) doit être monté dans Keycloak, sous
# /opt/keycloak/themes/atlas ; sans lui, Keycloak garde son écran d'origine.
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
#   IDP_GOOGLE_CLIENT_ID, IDP_GOOGLE_CLIENT_SECRET
#   IDP_MICROSOFT_CLIENT_ID, IDP_MICROSOFT_CLIENT_SECRET
#                       connexion Google / Microsoft des membres d'agence (plan, § 3.5) ; un
#                       fournisseur sans ses deux valeurs n'est pas créé (ni modifié)
#   IDP_TEST_PUBLIC_URL, IDP_TEST_INTERNAL_URL, IDP_TEST_CLIENT_SECRET
#                       fournisseur OIDC de test « test-sso » (pile stage seulement : realm
#                       atlas-sso-test créé par keycloak-stage-sso-test.sh), adresse vue du
#                       navigateur et adresse vue de Keycloak
#   USER_PROFILE_FILE   profil utilisateur du realm (défaut : /opt/atlas/user-profile.json, copie de
#                       infra/keycloak-atlas/user-profile.json) ; ignoré s'il est absent
set -euo pipefail

KCADM=/opt/keycloak/bin/kcadm.sh
SERVER="${KC_SERVER:-http://keycloak:8080}"
REALM="${KC_REALM:-myrealm}"
CLIENT_ID="atlas-frontend"
TEST_CLIENT_ID="atlas-tests"
FLOW="atlas browser"
PLATFORM_ROLES=(SUPER_ADMIN MODERATOR)
AGENCY_ROLES=(ADMIN MANAGER AGENT PRO ACCOUNTANT OWNER SUPER_ADMIN MODERATOR)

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
    -s "displayName=Atlas Immobilier" \
    -s "displayNameHtml=Atlas Immobilier" \
    -s loginTheme=atlas \
    -s emailTheme=atlas \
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
    -s 'enabledEventTypes=["LOGIN","LOGIN_ERROR","CODE_TO_TOKEN","CODE_TO_TOKEN_ERROR","REFRESH_TOKEN","REFRESH_TOKEN_ERROR","LOGOUT","LOGOUT_ERROR","UPDATE_PASSWORD","VERIFY_EMAIL","EXECUTE_ACTIONS","EXECUTE_ACTIONS_ERROR","UPDATE_TOTP","REMOVE_TOTP","SEND_RESET_PASSWORD","SEND_RESET_PASSWORD_ERROR","RESET_PASSWORD","RESET_PASSWORD_ERROR","IDENTITY_PROVIDER_LINK_ACCOUNT","IDENTITY_PROVIDER_FIRST_LOGIN","IDENTITY_PROVIDER_FIRST_LOGIN_ERROR","IDENTITY_PROVIDER_POST_LOGIN","IDENTITY_PROVIDER_POST_LOGIN_ERROR"]'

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

# Première adresse d'APP_URLS : « Revenir à l'application » et lien SMS du thème Atlas.
app_home="${APP_URLS%% *}"
app_home="${app_home%/}/"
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
    -s "baseUrl=${app_home}" \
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

# ACCOUNTANT (SF-25) : le backend le crée à la première invitation d'un comptable, mais sans lui ici
# il manquerait à la liste des rôles autorisés dans le jeton, et le comptable n'aurait aucun droit.
if ! "$KCADM" get roles/ACCOUNTANT -r "$REALM" >/dev/null 2>&1; then
    log "Rôle ACCOUNTANT créé."
    "$KCADM" create roles -r "$REALM" -s name=ACCOUNTANT \
        -s "description=Comptable d'agence : demandes de facture, règlements et revue comptable" \
        >/dev/null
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

# ---------------------------------------------------------------- portées des applications
# Applications privées d'agence (SF-28) : chaque client créé par Atlas peut demander ces portées.
# Le texte de l'écran de consentement est une clé du thème atlas (messages_fr|ar|en.properties),
# donc traduit ; il est remis à jour sur une portée déjà créée. offline_access existe déjà.
# Pas d'awk : l'image de Keycloak ne le fournit pas.
scope_id() {
    "$KCADM" get client-scopes -r "$REALM" --fields id,name --format csv --noquotes 2>/dev/null \
        | while IFS=, read -r id name; do
            if [ "$name" = "$1" ]; then printf '%s\n' "$id"; fi
        done
}
for entry in \
    'dossiers.read|${atlasScopeDossiersRead}' \
    'dossiers.write|${atlasScopeDossiersWrite}' \
    'dossiers.assign|${atlasScopeDossiersAssign}' \
    'annonces.read|${atlasScopeAnnoncesRead}' \
    'appointments.read|${atlasScopeAppointmentsRead}' \
    'appointments.write|${atlasScopeAppointmentsWrite}' \
    'tasks.write|${atlasScopeTasksWrite}' \
    'reports.read|${atlasScopeReportsRead}' \
    'webhooks.manage|${atlasScopeWebhooksManage}'; do
    name="${entry%%|*}"
    text="${entry#*|}"
    id="$(scope_id "$name")"
    if [ -z "$id" ]; then
        log "Portée ${name} créée."
        "$KCADM" create client-scopes -r "$REALM" \
            -s "name=${name}" -s protocol=openid-connect \
            -s 'attributes."include.in.token.scope"=true' \
            -s 'attributes."display.on.consent.screen"=true' \
            -s "attributes.\"consent.screen.text\"=${text}" >/dev/null
    else
        "$KCADM" update "client-scopes/${id}" -r "$REALM" \
            -s "attributes.\"consent.screen.text\"=${text}" >/dev/null
    fi
done

# ---------------------------------------------------------------- console Atlas depuis un assistant
# Client public unique (SF-29) : l'équipe Atlas consulte la console depuis Claude ou ChatGPT. Ses
# jetons ne valent que pour le serveur MCP de la plateforme (audience) et ne portent que les rôles
# de la plateforme. Les clients des agences sont créés par Atlas, pas ici.
MCP_CLIENT_ID="atlas-mcp-platform"
mcp_resource="${ATLAS_MCP_RESOURCE_URL:-${app_home}api/public/mcp}/platform"
mcp_settings=(
    -s "name=Atlas Plateforme (assistant)" -s enabled=true -s publicClient=true
    -s standardFlowEnabled=true -s implicitFlowEnabled=false
    -s directAccessGrantsEnabled=false -s serviceAccountsEnabled=false
    -s consentRequired=true -s fullScopeAllowed=false
    -s 'redirectUris=["https://claude.ai/api/mcp/auth_callback","http://localhost/callback","http://127.0.0.1/callback","https://chatgpt.com/connector_platform_oauth_redirect"]'
    -s 'attributes."pkce.code.challenge.method"=S256'
)
mcp_id="$(client_uuid "$MCP_CLIENT_ID")"
if [ -z "$mcp_id" ]; then
    log "Client ${MCP_CLIENT_ID} créé (${mcp_resource})."
    "$KCADM" create clients -r "$REALM" -s "clientId=${MCP_CLIENT_ID}" "${mcp_settings[@]}" >/dev/null
    mcp_id="$(client_uuid "$MCP_CLIENT_ID")"
    "$KCADM" create "clients/${mcp_id}/protocol-mappers/models" -r "$REALM" \
        -s name=mcp_audience -s protocol=openid-connect \
        -s protocolMapper=oidc-audience-mapper \
        -s "config.\"included.custom.audience\"=${mcp_resource}" \
        -s 'config."access.token.claim"=true' -s 'config."id.token.claim"=false' >/dev/null
else
    "$KCADM" update "clients/${mcp_id}" -r "$REALM" "${mcp_settings[@]}"
fi
mcp_roles="$(mktemp)"
printf '[%s,%s]' "$("$KCADM" get roles/SUPER_ADMIN -r "$REALM")" \
    "$("$KCADM" get roles/MODERATOR -r "$REALM")" > "$mcp_roles"
"$KCADM" create "clients/${mcp_id}/scope-mappings/realm" -r "$REALM" -f "$mcp_roles" >/dev/null
rm -f "$mcp_roles"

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

# ---------------------------------------------------------------- Google / Microsoft (plan, § 3.5)
# Réservé aux membres d'agence qui ont déjà un compte :
#   - première connexion : le compte Atlas de même e-mail est retrouvé, puis la personne le confirme
#     avec son mot de passe (et son code OTP si elle en a un). Aucun compte n'est créé ;
#   - à chaque connexion : refus pour l'équipe Atlas (mot de passe + OTP imposés) et les
#     propriétaires, OTP demandé à qui l'a configuré (sinon Google le contournerait).
FIRST_BROKER_FLOW="atlas first broker login"
POST_BROKER_FLOW="atlas post broker login"
# Clé de texte du thème Atlas (messages_fr / ar / en), donc dans la langue de la page.
DENY_MESSAGE="atlasBrokerDenied"

top_flow() {
    "$KCADM" create authentication/flows -r "$REALM" -s "alias=$1" -s providerId=basic-flow \
        -s topLevel=true -s builtIn=false -s "description=$2" >/dev/null
}

otp_if_configured() {
    local sub="$1 - OTP si configure"
    add_subflow "$1" "$sub" "Code OTP pour qui l'a configuré"
    set_requirement "$sub" "$(add_execution "$sub" conditional-user-configured)" REQUIRED
    set_requirement "$sub" "$(add_execution "$sub" auth-otp-form)" REQUIRED
}

# refus (avec message) pour l'équipe Atlas et les propriétaires, en sous-flux du flux <alias>
deny_roles() {
    local flow="$1" role sub deny_id
    for role in SUPER_ADMIN MODERATOR OWNER; do
        sub="${flow} refus ${role}"
        add_subflow "$flow" "$sub" "Refus pour ${role}"
        add_role_condition "$sub" "$role" false
        deny_id="$(add_execution "$sub" deny-access-authenticator)"
        set_requirement "$sub" "$deny_id" REQUIRED
        "$KCADM" create "authentication/executions/${deny_id}/config" -r "$REALM" \
            -s "alias=${sub} - message" -s "config.denyErrorMessage=${DENY_MESSAGE}" >/dev/null
    done
}

if flow_exists "$FIRST_BROKER_FLOW"; then
    log "Flux « ${FIRST_BROKER_FLOW} » déjà présent."
else
    log "Flux « ${FIRST_BROKER_FLOW} » : liaison à un compte existant seulement."
    top_flow "$FIRST_BROKER_FLOW" "Google / Microsoft : retrouve le compte de même e-mail, sans en créer"
    set_requirement "$FIRST_BROKER_FLOW" \
        "$(add_execution "$FIRST_BROKER_FLOW" idp-detect-existing-broker-user)" REQUIRED
    # Pas de refus par rôle ici : le compte n'est que repéré, pas encore authentifié, et la
    # condition de rôle ne s'y applique pas. Le refus est dans le flux d'après chaque connexion.
    set_requirement "$FIRST_BROKER_FLOW" \
        "$(add_execution "$FIRST_BROKER_FLOW" idp-username-password-form)" REQUIRED
    otp_if_configured "$FIRST_BROKER_FLOW"
fi

if flow_exists "$POST_BROKER_FLOW"; then
    log "Flux « ${POST_BROKER_FLOW} » déjà présent."
else
    log "Flux « ${POST_BROKER_FLOW} » : refus équipe Atlas et propriétaires, OTP si configuré."
    top_flow "$POST_BROKER_FLOW" "Après chaque connexion Google / Microsoft"
    deny_roles "$POST_BROKER_FLOW"
    otp_if_configured "$POST_BROKER_FLOW"
fi
# Un flux dont aucune étape ne s'applique (ni refus ni OTP : le cas normal) compte pour Keycloak
# comme une authentification ratée : « Allow access » le termine. Ajouté aussi à un flux existant.
if [ -z "$(execution_id "$POST_BROKER_FLOW" "Allow access")" ]; then
    set_requirement "$POST_BROKER_FLOW" \
        "$(add_execution "$POST_BROKER_FLOW" allow-access-authenticator)" REQUIRED
fi

# fournisseur <alias> <providerId> <nom affiché> <client id> <secret> [-s clé=valeur…]
idp_upsert() {
    local alias="$1" provider="$2" name="$3" client="$4" secret="$5"
    shift 5
    local common=(-s "alias=${alias}" -s "providerId=${provider}" -s "displayName=${name}"
        -s enabled=true -s trustEmail=false -s storeToken=false -s linkOnly=false
        -s "firstBrokerLoginFlowAlias=${FIRST_BROKER_FLOW}"
        -s "postBrokerLoginFlowAlias=${POST_BROKER_FLOW}"
        -s "config.clientId=${client}" -s "config.clientSecret=${secret}"
        -s config.syncMode=IMPORT -s config.guiOrder=1 "$@")
    if "$KCADM" get "identity-provider/instances/${alias}" -r "$REALM" >/dev/null 2>&1; then
        "$KCADM" update "identity-provider/instances/${alias}" -r "$REALM" "${common[@]}"
    else
        "$KCADM" create identity-provider/instances -r "$REALM" "${common[@]}" >/dev/null
    fi
    log "Fournisseur « ${name} » (${alias}) : liaison à un compte existant seulement."
}

if [ -n "${IDP_GOOGLE_CLIENT_ID:-}" ] && [ -n "${IDP_GOOGLE_CLIENT_SECRET:-}" ]; then
    idp_upsert google google Google "$IDP_GOOGLE_CLIENT_ID" "$IDP_GOOGLE_CLIENT_SECRET"
fi
if [ -n "${IDP_MICROSOFT_CLIENT_ID:-}" ] && [ -n "${IDP_MICROSOFT_CLIENT_SECRET:-}" ]; then
    idp_upsert microsoft microsoft Microsoft "$IDP_MICROSOFT_CLIENT_ID" "$IDP_MICROSOFT_CLIENT_SECRET"
fi
if [ -n "${IDP_TEST_PUBLIC_URL:-}" ] && [ -n "${IDP_TEST_CLIENT_SECRET:-}" ]; then
    internal="${IDP_TEST_INTERNAL_URL:-$IDP_TEST_PUBLIC_URL}"
    idp_upsert test-sso oidc "Fournisseur de test" atlas-broker "$IDP_TEST_CLIENT_SECRET" \
        -s "config.issuer=${IDP_TEST_PUBLIC_URL}" \
        -s "config.authorizationUrl=${IDP_TEST_PUBLIC_URL}/protocol/openid-connect/auth" \
        -s "config.tokenUrl=${internal}/protocol/openid-connect/token" \
        -s "config.jwksUrl=${internal}/protocol/openid-connect/certs" \
        -s "config.userInfoUrl=${internal}/protocol/openid-connect/userinfo" \
        -s config.validateSignature=true -s config.useJwksUrl=true -s config.pkceEnabled=true \
        -s config.pkceMethod=S256 -s config.clientAuthMethod=client_secret_post \
        -s "config.defaultScope=openid email profile"
fi

log "Terminé."
