# Plan — Connexion, déconnexion et mise en route (Keycloak)

- Statut : **validé** le 2026-12-17 (décisions au § 1), non commencé
- Périmètre : client `atlas-frontend` (SPA Angular), realm `myrealm`, backend resource server
- Hors périmètre (plus tard) : comptes acheteur/locataire, application mobile, BFF

> L'audit Keycloak repose sur `infra/keycloak/realm-export.json`. Le realm de production existait
> déjà (l'import ne l'a pas modifié) : ses réglages réels restent à lire (`kcadm get
> realms/myrealm`, sans secrets) avant d'appliquer quoi que ce soit en production.

## 1. Décisions

| # | Sujet | Décision |
|---|---|---|
| 1 | Architecture | **SPA durcie** (pas de BFF pour l'instant) |
| 2 | État de mise en route | **`GET /api/v1/me`**, calculé ; le JWT ne porte qu'identité, rôles et `org_id` |
| 3 | Comptes acheteur / locataire | Plus tard (l'espace client reste un lien à jeton) |
| 4 | Mot de passe oublié des propriétaires | **Réinitialisation par SMS via Atlas** (OTP existant + admin API) |
| 5 | Double authentification (OTP) | **Obligatoire** pour `SUPER_ADMIN` / `MODERATOR`, **facultative** pour les agences |
| 6 | Sessions | **30 min d'inactivité réelle**, **pas de « Se souvenir de moi »**, 10 h maximum |
| 7 | Connexion Google / Microsoft | **Oui**, membres d'agence seulement, liée à un compte existant |
| 8 | Application mobile | Plus tard (un seul client SPA) |
| 9 | Export du realm de production | Plus tard : les réglages sont scriptés et testés sur la pile stage d'abord |

Point ouvert avec un défaut : à l'**inscription** d'un propriétaire, Atlas continue de recevoir son
mot de passe (flux actuel inchangé). Alternative possible : le propriétaire le choisit sur l'écran
Keycloak après l'OTP (lien d'action).

## 2. Existant

### 2.1 Intégration actuelle

| Sujet | Existant | Fichier |
|---|---|---|
| Client OIDC | `angular-oauth2-oidc` 16, `APP_INITIALIZER` → `AuthService.init()` | `frontend/src/app/services/auth.service.ts`, `app.config.ts` |
| Flux | Authorization Code ; PKCE S256 envoyé (défaut de la librairie) | `auth.service.ts` |
| Stockage | `localStorage` : access, refresh, id token et `org_id` | `auth.service.ts` |
| Renouvellement | **Aucun** (`useSilentRefresh: false`, pas de `setupAutomaticSilentRefresh`) | — |
| Garde | `AuthGuard` : `returnUrl` en `sessionStorage` → `/login` | `guards/auth.guard.ts` |
| Intercepteur | `Bearer` + `X-Org-Id` (défaut `ORG-001`) | `interceptors/http-auth.interceptor.ts` |
| 401 | Toast « session expirée » → déconnexion locale → `/login` | `interceptors/correlation-id.interceptor.ts` |
| Déconnexion | `oauthService.logOut(true)` : **locale**, sans `end_session_endpoint` | `auth.service.ts` |
| Retour OIDC | `/auth/callback` = composant de `/login` ; échec → `/login` sans message | `app.routes.ts` |
| Backend | Resource server sans état ; signature et `iss` vérifiés ; `org_id` exigé hors `SUPER_ADMIN` | `backend/.../config/SecurityConfig.java` |
| Claims | `org_id` (attribut `orgId`), rôles dans `realm_access.roles` | `infra/keycloak/realm-export.json` |

### 2.2 Entrée par persona

| Persona | Création du compte | Identité | Mise en route métier |
|---|---|---|---|
| Admin d'agence | `/signup` → `agency_request` → `AgencyCreationService` → e-mail `UPDATE_PASSWORD` | Keycloak | `TrialChecklistService` (`/api/v1/onboarding/checklist`), `/pro/bienvenue`, tour guidé local |
| Manager / agent | Invitation (`UserService`, `TeamAdminService`) → e-mail `UPDATE_PASSWORD` | Keycloak | Tour guidé local |
| Propriétaire | `/proprietaire/inscription` : OTP SMS, mot de passe reçu par Atlas, compte créé par `KeycloakOwnerDirectory` (e-mail facultatif) | Atlas + Keycloak | `/proprietaire` |
| Équipe Atlas | Création manuelle | Keycloak | — |
| Acheteur / locataire | Pas de compte (lien `/espace-client/<token>`) | — | — |

`TenantOnboardingEntity` et `/api/v1/onboarding/progress|step|skip` n'ont aucun écran
(`03_technique/19_inventaire_ecrans.md`) : à supprimer ou à remplacer par le bloc `onboarding` de
`/me` (§ 4.2), pour ne garder qu'une source.

### 2.3 Écarts

1. **Pas de renouvellement** : à l'expiration de l'access token (5 min par défaut), les appels partent
   sans `Authorization` → 401 → « session expirée ». À vérifier en priorité sur le realm de production.
2. **Déconnexion locale** : la session SSO survit ; « Se connecter » reconnecte sans mot de passe
   (risque sur un poste d'agence partagé).
3. **Jetons dans `localStorage`**, lisibles par tout script injecté.
4. **Password grant ouvert** (`directAccessGrantsEnabled: true`) sur le client public.
5. **PKCE non imposé** côté Keycloak (`pkce.code.challenge.method` absent).
6. **Redirections larges** (`https://afroware.app/*`, `http://localhost:4200/*` sur le client de
   production), aucune `post.logout.redirect.uris`.
7. **Realm sans garde-fous** : ni brute force, ni événements, ni politique de mot de passe, ni SMTP
   (les invitations `executeActionsEmail` échouent sans SMTP), lien d'invitation valable 12 h.
8. **Propriétaire sans e-mail = pas de mot de passe oublié** (Keycloak ne réinitialise que par e-mail).
9. **`org_id` saisi ou par défaut** (`ORG-001`) avant la connexion, corrigé seulement au retour et si
   le claim existe.
10. **Erreurs OIDC muettes** ; `/login` connecté renvoie vers `/dashboard` au lieu de `homeUrl()` ;
    `router.navigate([returnUrl])` casse une adresse avec paramètres (`navigateByUrl` attendu).
11. **`showDebugInformation: true`** en production ; **aucune synchronisation entre onglets**.
12. **Cache du service worker** non vidé à la déconnexion (réponses `/api` selon `dataGroups`).

## 3. Configuration Keycloak cible

Appliquée par un script `kcadm` idempotent (même forme que `infra/scripts/keycloak-stage-setup.sh`),
sur la pile stage d'abord ; `realm-export.json` est aligné pour les nouveaux environnements.

### 3.1 Realm

| Réglage | Valeur |
|---|---|
| `accessTokenLifespan` | 300 s |
| `ssoSessionIdleTimeout` | 1 800 s |
| `ssoSessionMaxLifespan` | 36 000 s |
| `rememberMe` | `false` |
| `revokeRefreshToken` / `refreshTokenMaxReuse` | `true` / `0` |
| `bruteForceProtected` | `true` (5 échecs, attente progressive) |
| `passwordPolicy` | `length(10) and notUsername and notEmail and passwordHistory(3)` |
| `actionTokenGeneratedByAdminLifespan` | 259 200 s (72 h, invitations) |
| `registrationAllowed` | `false` |
| `resetPasswordAllowed` | `true` |
| `eventsEnabled`, `adminEventsEnabled` | `true`, conservation 30 j |
| `enabledEventTypes` | `LOGIN(_ERROR)`, `CODE_TO_TOKEN(_ERROR)`, `REFRESH_TOKEN(_ERROR)`, `LOGOUT(_ERROR)`, `UPDATE_PASSWORD`, `VERIFY_EMAIL`, `EXECUTE_ACTIONS`, `UPDATE_TOTP`, `RESET_PASSWORD(_ERROR)`, `IDENTITY_PROVIDER_LINK_ACCOUNT`, `IDENTITY_PROVIDER_FIRST_LOGIN` |
| `smtpServer` | fournisseur transactionnel, expéditeur Atlas |
| `internationalizationEnabled` | `fr` (défaut), `ar`, `en` |
| Thèmes `login`, `email` | thème Atlas (phase 3) |

### 3.2 Client `atlas-frontend` (un client par environnement)

| Réglage | Valeur |
|---|---|
| `publicClient`, `standardFlowEnabled` | `true` |
| `implicitFlowEnabled`, `directAccessGrantsEnabled` | `false` |
| `pkce.code.challenge.method` | `S256` |
| `redirectUris` | exactes : `https://afroware.app/auth/callback` (local : `http://localhost:4200/auth/callback`, `http://localhost/auth/callback`) |
| `post.logout.redirect.uris` | `https://afroware.app/##https://afroware.app/login` (et équivalents locaux) |
| `webOrigins` | origines exactes |
| `fullScopeAllowed` | `false`, mappers explicites |

Client séparé `atlas-tests` (password grant) pour les scripts et les tests, absent du realm de
production.

### 3.3 Claims

`sub`, `email`, `email_verified`, `preferred_username`, `name`, `realm_access.roles`, `org_id`. Rien
de métier dans le jeton (mise en route, abonnement, modules) : ces états restent déduits par Atlas.

### 3.4 Actions requises et flux

- Invitations d'agence : `executeActionsEmail(["VERIFY_EMAIL","UPDATE_PASSWORD"])`.
- Flux « browser » conditionnel : `CONFIGURE_TOTP` obligatoire si `SUPER_ADMIN` ou `MODERATOR` ;
  facultatif pour les autres (activé depuis la console de compte, déjà liée dans *Paramètres →
  Sécurité*).
- `UPDATE_PROFILE` seulement si prénom ou nom manquent. Les CGU restent dans Atlas.

### 3.5 Connexion Google / Microsoft (phase 2)

- Fournisseurs d'identité `google` et `microsoft`, clients OAuth distincts de ceux de l'agenda
  (`atlas.calendar.*`).
- Flux de première connexion remplacé : retrouver le compte existant de même e-mail, puis le
  confirmer (réauthentification ou lien par e-mail). **Aucune création de compte** : sans compte,
  message « Aucun compte Atlas pour cette adresse : demandez une invitation à votre agence ».
- `trustEmail: false` (pas de liaison sur la seule adresse).
- Réservé aux membres d'agence : refusé pour `SUPER_ADMIN` / `MODERATOR` (mot de passe + OTP) et
  pour les propriétaires.

**Réalisé** (`keycloak-realm-hardening.sh`, essayé sur la pile stage) :

- Un fournisseur n'est créé que si ses deux valeurs sont fournies (`IDP_GOOGLE_CLIENT_ID/SECRET`,
  `IDP_MICROSOFT_CLIENT_ID/SECRET` ; sur stage `STAGE_GOOGLE_*`, `STAGE_MICROSOFT_*`). Adresse de
  retour à déclarer chez Google / Microsoft : `<keycloak>/realms/myrealm/broker/<google|microsoft>/endpoint`.
- Flux « atlas first broker login » : compte existant de même e-mail (sinon refus, aucun compte
  créé), mot de passe Atlas pour confirmer la liaison, OTP si la personne en a un.
- Flux « atlas post broker login », à chaque connexion : refus avec message pour `SUPER_ADMIN`,
  `MODERATOR`, `OWNER` ; OTP si configuré ; « Allow access » en dernier (sans lui, un flux dont
  aucune étape ne s'applique compte comme un échec).
- Limite : le refus par rôle ne peut pas se faire avant la liaison (le compte n'est que repéré, la
  condition de rôle ne s'y évalue pas). Un compte de l'équipe Atlas qui donne son mot de passe peut
  donc être lié, mais chaque connexion par ce fournisseur est refusée.
- Les messages de refus viennent du thème Atlas (phase 3), en français, arabe et anglais.
- Stage : faux fournisseur « Fournisseur de test » (realm `atlas-sso-test`,
  `infra/scripts/keycloak-stage-sso-test.sh`), comptes `sso-manager` (lié à `manager`),
  `sso-admin` (e-mail de `superadmin` : refusé), `sso-inconnu` (refusé), mot de passe
  `sso-test-2026`.

## 4. Plan par phases

### Phase 1 — SPA durcie

**Keycloak** : § 3.1 à 3.4, appliqués par `infra/scripts/keycloak-realm-hardening.sh` (idempotent ;
`APP_URLS` obligatoire, `CREATE_TEST_CLIENT=1` hors production, `SMTP_*` facultatifs), lancé par le
conteneur `keycloak-setup` de la pile stage (e-mails vers Mailpit, http://localhost:8025).
`realm-export.json` reprend les réglages simples pour un realm neuf ; le flux OTP de l'équipe Atlas
ne vient que du script. `infra/keycloak/get-token.sh` utilise `atlas-tests`.

**Frontend**

1. Renouvellement automatique par refresh token (rotation), avec un verrou dans l'onglet (promesse
   partagée) et entre onglets (`navigator.locks.request('atlas-refresh', …)`) ; avant d'appeler
   Keycloak, relire le stockage (un autre onglet a pu rafraîchir).
2. Sur 401 : un seul refresh puis la requête est rejouée ; écran « session expirée » seulement si le
   refresh échoue.
3. Stockage (`services/auth-token-storage.ts`) : access et id token en mémoire, nonce et vérificateur
   PKCE en `sessionStorage`, **refresh token en `localStorage`, une seule chaîne pour tous les
   onglets**. Révisé après essai sur la pile stage : avec la rotation (`refreshTokenMaxReuse = 0`),
   une deuxième chaîne dans la même session SSO reçoit `invalid_grant — Stale token`, et rejouer un
   ancien refresh token ferme la session du client pour toutes les chaînes. Un nouvel onglet
   renouvelle donc depuis la chaîne partagée, sous le verrou entre onglets, et diffuse les nouveaux
   jetons par `BroadcastChannel` ; `prompt=none` n'est pas utilisé. Risque accepté : un script injecté
   peut lire le refresh token (comme avant) ; il ne vit que 30 min sans activité et 10 h au plus, et
   sa réutilisation après rotation ferme la session.
4. **Inactivité réelle de 30 min** : Keycloak compte l'inactivité par les refresh, un onglet ouvert
   garderait la session indéfiniment. La SPA suit clics, touches et navigation (partagés entre
   onglets) ; avertissement à 28 min (« Toujours là ? »), à 30 min arrêt du refresh et déconnexion
   complète.
5. Déconnexion complète : annuler les requêtes en cours, vider l'état, `org_id`, l'accès support et le
   cache `ngsw` des réponses `/api`, prévenir les autres onglets (`BroadcastChannel('atlas-auth')`),
   puis `end_session_endpoint` avec `id_token_hint`, `client_id`, `post_logout_redirect_uri`.
6. `org_id` uniquement depuis le jeton en mode OIDC (champ et défaut `ORG-001` gardés pour le mode
   démo) ; jeton sans `org_id` hors plateforme → écran « compte non rattaché ».
7. Composant de retour `/auth/callback` dédié : messages en français par `error`
   (`access_denied`, `login_required`, `temporarily_unavailable`), état invalide → nouvelle connexion
   propre, `returnUrl` validé (chemin interne, jamais `//`) puis `navigateByUrl`, à défaut
   `homeUrl()`. `showDebugInformation` hors production seulement.

**Backend** : invitations avec `VERIFY_EMAIL` + `UPDATE_PASSWORD`, erreur explicite quand l'envoi
échoue faute de SMTP.

**Tests** : Vitest (verrou de refresh, retour OIDC, validation de `returnUrl`, inactivité,
déconnexion) ; parcours Playwright sur la pile stage avec le vrai Keycloak (connexion, expiration,
refresh, déconnexion, reconnexion qui redemande le mot de passe).

### Phase 2 — Mise en route et accès

1. `GET /api/v1/me` + bloc `onboarding` calculé :
   `{ "persona": "AGENCY_ADMIN", "pending": ["AGENCY_INFO"], "next": "/pro/bienvenue" }`.
2. `OnboardingGuard` après `AuthGuard` : étape bloquante en attente → redirection vers l'étape ; les
   étapes facultatives restent dans `/pro/bienvenue`.
   - Admin d'agence : `AGENCY_INFO` (nom légal, ville, téléphone), bloquant ; logo et équipe
     facultatifs.
   - Membre : `PROFILE_PHONE`, bloquant seulement si l'agence utilise la téléphonie Twilio.
   - Propriétaire : ajout facultatif d'un e-mail.
   - Équipe Atlas : rien côté Atlas.
3. Étapes idempotentes (`PUT` sur `/me`, `/organization`), étape suivante recalculée par le serveur
   (reprise naturelle), bouton désactivé pendant l'envoi.
4. Après un changement de rôle ou d'organisation : pas de code dédié. Keycloak relit rôles et
   mappers à chaque renouvellement (jeton de 5 min), donc le changement est pris en compte en
   5 minutes au plus ; `reconnect()` reste le recours immédiat.
5. Mot de passe oublié des propriétaires par SMS : page `/proprietaire/mot-de-passe` (téléphone →
   code → nouveau mot de passe), `PhoneVerificationService` avec l'objet `OWNER_PASSWORD_RESET` et
   ses limites, `resetPassword` puis fermeture de toutes les sessions de l'utilisateur
   (`users().get(id).logout()`). Lien depuis l'écran Keycloak « Mot de passe oublié ».
6. Connexion Google / Microsoft (§ 3.5).

### Phase 3 — Expérience et suivi

1. **Thème Atlas** (`infra/keycloak-atlas/themes/atlas`, connexion et e-mails), en français et en
   arabe (droite à gauche), anglais en secours. Il hérite du thème `keycloak` ; seule page recopiée :
   `login-reset-password.ftl`, pour le lien « Réinitialiser par SMS » des propriétaires (à comparer
   avec l'original à chaque montée de version). Posé par `keycloak-realm-hardening.sh`, qui fixe
   aussi `baseUrl` du client (« Revenir à l'application », lien SMS).
2. **Après déconnexion** : fait en phase 1 (`/login?state=deconnecte|inactivite|expiree`, adresse
   courante gardée à l'expiration). Le portail public n'a pas de bouton de déconnexion.
3. **Événements Keycloak vers ELK** : journal JSON lu par Filebeat ; Logstash écrit les événements
   dans `atlas-auth-*` avec les seuls champs `type`, `error`, `clientId`, `userId`, `ipAddress`,
   `realmId`, `identity_provider`, `operationType`, `resourceType`, `resourcePath` — jamais
   l'identifiant saisi ni l'e-mail. Recherches Kibana (KQL) :
   - échecs de connexion par motif : `auth.type : "LOGIN_ERROR"`, réparti par `auth.error` ;
   - rotation ou réutilisation : `auth.type : "REFRESH_TOKEN_ERROR"` ;
   - invitations envoyées : `auth.operationType : "ACTION" and auth.resourcePath : *execute-actions-email` ;
   - mots de passe choisis : `auth.type : "UPDATE_PASSWORD"` ;
   - Google / Microsoft : `auth.type : IDENTITY_PROVIDER_*`.

   **Reste à faire** : le tableau de bord Kibana lui-même. « Invitation sans mot de passe sous
   72 h » demande de rapprocher deux événements : Kibana ne le fait pas seul.
4. **Abandons de la mise en route** (`account/OnboardingFunnel`, tableau Grafana « Atlas Business
   KPIs ») : `onboarding_step_done_total{step}` et `onboarding_agencies{state}` (agences de plus de
   7 jours, coordonnées complètes ou non). `PROFILE_PHONE` n'a que le compteur : Atlas n'a pas la
   liste des membres, qui est dans Keycloak.

**Production — avant toute recréation du conteneur Keycloak.** Dans `docker-compose.yml`, les
comptes sont dans une base H2 à l'intérieur du conteneur, sans volume : le recréer les efface. Le
thème et le journal sont donc dans un fichier à part, `docker-compose.keycloak-atlas.yml` :

1. `infra/scripts/keycloak-data-to-volume.sh` copie les données dans le volume `keycloak_data` et
   garde une archive ;
2. `docker compose -f docker-compose.yml -f docker-compose.keycloak-atlas.yml up -d`, les deux
   fichiers ensemble à chaque fois ;
3. `keycloak-realm-hardening.sh`, après lecture de l'export du realm (§ 7).

`infra/keycloak/` est le dossier d'import : Keycloak lit chaque `.json` comme un realm et ne démarre
pas s'il en trouve un autre. Le reste va dans `infra/keycloak-atlas/`. La politique de mot de passe
n'est pas dans `realm-export.json` (les comptes de démo, mot de passe `demo`, feraient échouer
l'import) : le script la pose.

## 5. Séquences

```
CONNEXION
SPA : AuthGuard → returnUrl validé → code_verifier, state, nonce → /auth (code_challenge S256)
Keycloak : écran Atlas (+ actions requises) → /auth/callback?code&state
SPA : vérifie state → POST /token (code + verifier) → access 5 min, refresh rotatif, id_token
SPA : GET /api/v1/me → pending bloquant ? étape : navigateByUrl(returnUrl)

RENOUVELLEMENT (plusieurs onglets)
Onglet A : verrou 'atlas-refresh' → POST /token (R1) → access2 + R2 (R1 révoqué) → libère
Onglet B : verrou → relit le stockage, jeton frais → aucun appel
401 : un refresh (verrou) → requête rejouée ; échec → session expirée

INACTIVITÉ
Activité (tous onglets) → horodatage partagé ; 28 min → avertissement ; 30 min → DÉCONNEXION

MISE EN ROUTE (admin d'agence, première connexion)
GET /me → pending [AGENCY_INFO] → formulaire → PUT /organization → pending [] → next
(rôle / organisation changés → refreshToken() → nouveaux claims)

DÉCONNEXION
Onglet : annule, vide état / org_id / cache /api → BroadcastChannel 'logout'
→ end_session (id_token_hint, client_id, post_logout_redirect_uri) → session SSO fermée
Autres onglets : vident leur état → /login?deconnecte=1
```

## 6. Cas limites

- Boucle connexion → retour → connexion : compteur d'échecs de retour en `sessionStorage`, au
  deuxième échec un message avec « Réessayer ». `/login`, `/auth/callback` et `/onboarding/**`
  échappent à l'`OnboardingGuard`.
- La mise en route ne renvoie jamais vers `/login` sur un 403 métier, seulement sur un refresh
  refusé.
- Démarrage : les gardes attendent la promesse de `init()`.
- Compte désactivé : écran Keycloak ; agence suspendue (`ORG_SUSPENDED`) : écran dédié.
- Horloge locale décalée : se fier à `expires_in` (marge 30 s) plutôt qu'à `exp`.

## 7. Plus tard

- Comptes acheteur / locataire (favoris, alertes).
- Application mobile : client Keycloak séparé, redirection par schéma d'URL ou App Link, stockage
  Keychain / Keystore.
- BFF (cookie `HttpOnly`, session Redis) si un audit l'exige.
- Application au realm de production, après lecture de son export.
