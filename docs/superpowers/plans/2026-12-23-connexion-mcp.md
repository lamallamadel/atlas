# Connexion MCP Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** un membre d'agence interroge Atlas et y crée tâches, rendez-vous, notes et leads depuis Claude ou ChatGPT ; l'équipe plateforme consulte sa console de la même façon.

**Architecture:** serveur MCP écrit à la main dans le backend Java (HTTP sans session, réponses JSON). Il réutilise les outils et les droits d'`AssistantTools`, et les applications, accords et retraits de SF-28. Chaque assistant connecté est un client Keycloak public propre à l'agence.

**Tech Stack:** Spring Boot 4 / Java 25, Keycloak 24.0.5, Angular 21, Playwright.

**Spec:** `docs/atlas-immobilier/02_fonctionnel/specs/SF-29_mcp_et_fournisseurs_ia.md` (EX-MCP-001 à 011, R-MCP-01 à 04, CA-MCP-002 à 004)

## Ce que la documentation change (lue le 2026-12-23)

| Constat | Conséquence | Source |
|---|---|---|
| La révision MCP `2026-07-28` supprime `initialize`, exige `server/discover`, `_meta`, les en-têtes `MCP-Protocol-Version`, `Mcp-Method`, `Mcp-Name`, et `resultType` dans chaque résultat | Serveur à **deux époques** : `2026-07-28`, et `2025-11-25` / `2025-06-18` par `initialize`. Claude ne dit pas quelle version il parle | [changelog](https://modelcontextprotocol.io/specification/2026-07-28/changelog), [transport](https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/streamable-http) |
| Un jeton doit avoir été émis pour ce serveur (`aud`) | Audience posée par un mapper Keycloak et vérifiée à chaque appel | [autorisation](https://modelcontextprotocol.io/specification/2026-07-28/basic/authorization) |
| Claude accepte un identifiant client sans secret ; retour `https://claude.ai/api/mcp/auth_callback` ; Claude Code revient sur la machine, sur n'importe quel port | Client public confirmé ; règle du port à essayer sur Keycloak 24 | [Claude](https://claude.com/docs/connectors/building/authentication.md) |
| ChatGPT utilise un identifiant fourni à la main ; son adresse de retour est fixe ou propre au connecteur | L'administrateur colle l'adresse affichée par ChatGPT. Client **sans secret** : non dit par OpenAI, à essayer | [OpenAI](https://developers.openai.com/plugins/build/auth), [mode développeur](https://developers.openai.com/api/docs/guides/developer-mode.md) |
| ChatGPT traite comme écriture tout outil sans `readOnlyHint` | Annotation obligatoire sur chaque outil | idem |

## Global Constraints

- Aucun message à un client, aucun changement de statut (D-MCP-02) ; plateforme en consultation seule (D-MCP-03).
- Aucun téléphone ni e-mail de client dans une réponse (EX-MCP-007).
- Clients **publics**, PKCE S256, consentement demandé, sans compte de service, sans secret (R-MCP-03).
- Un jeton `atlas-mcp-` n'ouvre que `/api/public/mcp` ; un jeton `atlas-app-` ne l'ouvre pas (R-MCP-02).
- 60 appels par minute et **par membre**.
- Migration portable `V223` ou plus : revérifier sur `master` le jour de l'écriture.
- Textes en français ; design system ; fichier frontend jamais nommé `api-*`.
- Pas de SDK MCP.

## Review Focus

1. Jeton d'un membre qui a quitté l'agence ou perdu son rôle : refusé dès l'appel suivant l'expiration, et l'accord est retiré. Test : Task 4.
2. Même demande envoyée deux fois par l'assistant (délai dépassé) : pas de tâche ni de lead en double. Test : Task 6.
3. Texte d'un dossier contenant des instructions pour l'assistant : l'outil le rend comme donnée ; aucune écriture n'est possible sans appel explicite d'un outil d'écriture. Test : Task 5.
4. Client de l'ancienne époque qui envoie `initialize` puis `notifications/initialized` : il obtient ses outils. Test : Task 3.
5. Agence en lecture seule : les lectures passent, les écritures sont refusées avec la raison. Test : Task 6.

## Décisions proposées (à confirmer)

- **D-MCP-08 Activation** : l'administrateur active en créant une connexion (« Claude », « Claude Code », « ChatGPT »), une de chaque au plus ; la supprimer coupe tous ses jetons (EX-MCP-005). Le module `addon.mcp`, actif par défaut, permet à Atlas de couper une agence.
- **D-MCP-09 Comptable** : pas de connexion en première version ; aucun outil ne concerne la comptabilité.
- **D-MCP-10 Lecture seule** : le refus revient comme erreur d'outil (`isError`, `SUBSCRIPTION_READ_ONLY`) et non en HTTP 402, que l'assistant prendrait pour une panne de connexion. Change la forme de CA-MCP-003, pas le fond.

---

### Task 1 : Essai Keycloak et assistants réels (bloquant)

Rien d'autre ne commence avant : un refus ici change la conception.

**Files:** Create: `docs/atlas-immobilier/03_technique/21_mcp_essai_keycloak.md` (résultats seulement ; aucun code gardé)

- [ ] **Step 1 :** Keycloak 24.0.5 local, client public, PKCE S256, consentement, mapper d'audience. Vérifier : `aud` présent ; paramètre `resource` ignoré sans erreur ; retour `http://localhost:<port quelconque>/callback` et `http://127.0.0.1:<port>/callback` acceptés ; `offline_access` avec rotation ; `code_challenge_methods_supported`, `token_endpoint_auth_methods_supported` et `authorization_response_iss_parameter_supported` dans les métadonnées.
- [ ] **Step 2 :** petit serveur jetable accessible par Internet, avec un vrai compte Claude puis un vrai compte ChatGPT : connexion avec identifiant client seul, version de protocole envoyée, adresse de retour exacte.
- [ ] **Step 3 :** écrire oui/non pour chaque point. Expected: Claude et Claude Code « oui » partout. Si ChatGPT exige un secret, il sort de la première version (décision d'Adel).

---

### Task 2 : Type d'application MCP

**Files:**
- Create: `backend/src/main/resources/db/migration/V223__Oauth_app_kind.sql`, `oauthapps/OAuthAppKind.java`
- Modify: `oauthapps/OAuthApp.java`, `OAuthAppService.java`, `OAuthClientDirectory.java`, `KeycloakOAuthClientDirectory.java`, `MockOAuthClientDirectory.java`, `OAuthScope.java`, `infra/scripts/keycloak-realm-hardening.sh`, `infra/keycloak-atlas/themes/atlas/login/messages/messages_{fr,ar,en}.properties`
- Test: `oauthapps/McpConnectionBackendE2ETest.java`

**Interfaces:**
- `enum OAuthAppKind { SERVER, MCP }` ; colonnes `oauth_app.kind VARCHAR(16) NOT NULL DEFAULT 'SERVER'` et `assistant VARCHAR(20)` (`CLAUDE`, `CLAUDE_CODE`, `CHATGPT`).
- `ClientSpec` gagne `OAuthAppKind kind` ; `create` renvoie `null` (pas de secret) pour `MCP`.
- `OAuthAppService.createMcp(String orgId, Assistant assistant, String redirectUri): OAuthApp`, identifiant `atlas-mcp-<16 hex>`.
- Portées nouvelles : `reports.read`, `tasks.write`, `appointments.write`, avec leurs textes de consentement dans les trois langues.

- [ ] **Step 1 : Tests qui échouent** : `claudeConnectionHasNoSecretAndTheExactCallback` ; `secondClaudeConnectionIsRefused` (409 `MCP_CONNECTION_EXISTS`) ; `chatGptNeedsAnHttpsCallbackOnChatgptCom` (400 sinon) ; `mcpAppHasNoAgencyAccessNorSecretRotation` (409) ; `existingAppsStayServer`.
- [ ] **Step 2 : Lancer** : FAIL. **Step 3 : Implémenter** : `publicClient=true`, `serviceAccountsEnabled=false`, mapper `oidc-audience-mapper` (`included.custom.audience` = `atlas.mcp.resource-url`). **Step 4 :** PASS, avec `OAuth*Test`.
- [ ] **Step 5 : Commit** `feat(mcp): connexions d'assistant, clients publics (SF-29, lot 1)`

---

### Task 3 : Protocole, sans données

**Files:**
- Create: `mcp/McpProtocol.java` (JSON-RPC, versions, erreurs), `mcp/McpController.java`, `mcp/McpTool.java`
- Test: `mcp/McpProtocolTest.java`

**Interfaces:**
- `record McpTool(String name, String title, String description, Map<String,Object> inputSchema, OAuthScope scope, boolean readOnly)`
- `McpProtocol.handle(JsonNode request, McpHeaders headers, McpToolset tools): McpAnswer(int status, JsonNode body)`
- `interface McpToolset { List<McpTool> list(); Object call(String name, Map<String,Object> input); }`

- [ ] **Step 1 : Tests qui échouent**, un par ligne :

| Entrée | Réponse attendue |
|---|---|
| `server/discover` en `2026-07-28` | 200, `resultType: complete`, trois versions |
| `initialize` en `2025-11-25` | 200, même version, capacité `tools` |
| notification | 202 sans corps |
| `tools/list` en `2026-07-28` | `ttlMs`, `cacheScope: "private"`, annotations `readOnlyHint` |
| version inconnue | 400, `-32022`, `supported` |
| en-tête différent de `_meta` ou manquant | 400, `-32020` |
| méthode inconnue | 404, `-32601` (200 pour l'ancienne époque) |
| outil inconnu | `-32602` |
| échec d'un outil | 200, `isError: true` |
| `GET`, `DELETE` | 405 |
| `Origin` étranger | 403 |
| lot JSON-RPC (tableau) | 400 |

- [ ] **Step 2 : Lancer** : FAIL. **Step 3 : Implémenter**. **Step 4 :** PASS.
- [ ] **Step 5 : Commit** `feat(mcp): protocole MCP, deux époques (SF-29, lot 1)`

---

### Task 4 : Accès, `POST /api/public/mcp`

**Files:**
- Create: `mcp/McpAuthenticationFilter.java`, `mcp/ProtectedResourceMetadataController.java`
- Modify: `config/SecurityConfig.java` (chemin public ; `isApplicationToken` couvre `atlas-mcp-`), `filter/TenantFilter.java`, `config/HibernateFilterInterceptor.java`, `filter/PublicApiRateLimitFilter.java`, `filter/RateLimitFilter.java`, `oauthapps/OAuthCallerResolver.java`, `entitlement/Feature.java` (`ADDON_MCP`), gardes d'abonnement et de suspension, `application.yml` (`atlas.mcp.resource-url`)
- Test: `mcp/McpAccessBackendE2ETest.java`

**Interfaces:**
- `OAuthCallerResolver.resolve(auth, clientId, OAuthAppKind expected)`.
- `GET /api/public/mcp/.well-known/oauth-protected-resource` → `resource` (égal à l'adresse saisie dans Claude), un seul `authorization_servers`, `scopes_supported`.

- [ ] **Step 1 : Tests qui échouent** : `withoutTokenAnswers401WithTheMetadataAddress` ; `metadataIsPublic` ; `privateAppTokenIsRefused` ; `mcpTokenOpensNeitherApiV1NorPublicV1` ; `wrongAudienceIs401` ; `deletedConnectionRefusesRunningTokens` ; `revokedGrantIs401` ; `moduleOffIs403` ; `suspendedAgencyIs403` ; `accountantAndOwnerAreRefused` ; `memberWhoLeftIsRefused` ; `limitIsPerMemberNotPerAgency` ; `apiKeyIsRefused` ; `tenantIsClearedAfterTheCall`.
- [ ] **Step 2 : Lancer** : FAIL. **Step 3 : Implémenter**. **Step 4 :** PASS, plus `PublicApiOAuthBackendE2ETest`, `TenantIsolationSweepBackendE2ETest`, `AccountantRightsBackendE2ETest`.
- [ ] **Step 5 : Commit** `feat(mcp): accès au serveur MCP d'agence (SF-29, lot 1)`

---

### Task 5 : Outils de lecture

**Files:** Create: `mcp/AgencyToolset.java` ; Test: `mcp/McpReadToolsBackendE2ETest.java`

**Interfaces:** `AgencyToolset implements McpToolset`, délègue à `AssistantTools.available()` et `run()`. Portées : `chercher_dossiers`, `lire_dossier`, `mes_relances`, `biens_pour_client` → `dossiers.read` ; `chercher_biens` → `annonces.read` ; `agenda` → `appointments.read` ; `chiffres_agence` → `reports.read`. Un outil d'`AssistantTools` sans portée déclarée fait échouer un test.

- [ ] **Step 1 : Tests qui échouent** : `toolsFollowRoleAndScopes` ; `restrictedAgentSeesOnlyHisDossiers` (CA-MCP-002) ; `anotherAgencyIsNeverReadable` ; `noPhoneNorEmailInAnyAnswer` (dossier semé avec téléphone et e-mail, tous les outils appelés) ; `linksAreAbsolute` ; `everyAssistantToolDeclaresItsScope` ; `dossierTextIsReturnedAsData` ; `missingScopeAnswers403InsufficientScope`.
- [ ] **Step 2 : Lancer** : FAIL. **Step 3 : Implémenter**. **Step 4 :** PASS.
- [ ] **Step 5 : Commit** `feat(mcp): lecture depuis un assistant externe (SF-29, lot 1)`

---

### Task 6 : Actions internes

**Files:** Create: `mcp/AgencyActions.java` ; Modify: `mcp/AgencyToolset.java` ; Test: `mcp/McpActionsBackendE2ETest.java`

**Interfaces:**
- `creer_tache(titre, echeance?, dossier_id?, description?)` → `TaskService.create`, `tasks.write`
- `creer_rendez_vous(dossier_id, debut, fin?, lieu?, notes?)` → `AppointmentService.create`, `appointments.write` ; **sans rappel au client** (`reminderChannels` vide)
- `ajouter_note(dossier_id, texte)` → `PublicApiLeadService.addNote`, `dossiers.write`
- `creer_lead(nom, telephone?, email?, projet?)` → `PublicApiLeadService.createLead`, `dossiers.write`, sans consentement
- Tous : `readOnlyHint: false`, `destructiveHint: false` ; signature « Nom via « Claude » ».

- [ ] **Step 1 : Tests qui échouent** : `eachActionWritesWithTheMemberAndAssistantName` ; `sameCallWithinTwoMinutesWritesOnce` (même membre, même outil, mêmes arguments : la première réponse est rendue) ; `readOnlyAgencyReadsButDoesNotWrite` (CA-MCP-003) ; `otherAgentsDossierIsNotFoundForARestrictedAgent` ; `creatingAnAppointmentSendsNothingToTheClient` (aucune ligne `outbound_message`) ; `noToolSendsMessagesNorChangesStatus` (liste exacte des outils).
- [ ] **Step 2 : Lancer** : FAIL. **Step 3 : Implémenter**. **Step 4 :** PASS.
- [ ] **Step 5 : Commit** `feat(mcp): tâches, rendez-vous, notes et leads (SF-29, lot 2)`

---

### Task 7 : Écran agence

**Files:**
- Create: `controller` `mcp/McpConnectionController.java` (`/api/v1/integrations/mcp`), `frontend/src/app/pages/settings/mcp-settings.component.ts` + spec, `services/mcp-connections.service.ts`
- Modify: `app.routes.ts` (`parametres/mcp`, tous les membres sauf comptable), `settings-shell.component.ts`, `llm-provider-settings.component.ts` (devient un onglet)

**Interfaces:** `GET /api/v1/integrations/mcp` (membre : adresse, connexions, identifiants) ; `POST` et `DELETE /{id}` (`ADMIN`). Onglets `?onglet=connexion|acces|fournisseur` ; `fournisseur` pour `ADMIN` et `MANAGER`.

- [ ] **Step 1 : Tests qui échouent** : `memberCannotCreateNorDelete` ; écran : accord sur la sortie des données hors du Maroc exigé avant l'activation ; agent sans bouton d'activation ; étapes propres à chaque assistant ; retrait d'un accès ; échec de lecture affiché ; lecture seule.
- [ ] **Step 2 : Lancer** : FAIL. **Step 3 : Implémenter**. **Step 4 :** PASS, `npm run lint`, `lint:ds-colors`, `untested_routes.py --check`, `routes_sans_ecran.py`.
- [ ] **Step 5 : Commit** `feat(mcp): écran MCP et IA de l'agence (SF-29, lot 3)`

---

### Task 8 : Connexion plateforme

**Files:**
- Create: `mcp/PlatformToolset.java`, `mcp/PlatformMcpController.java` (`POST /api/public/mcp/platform` et ses métadonnées)
- Modify: `keycloak-realm-hardening.sh` (client public `atlas-mcp-platform`), `platform/PlatformJournal`, `journal-actions.ts` (`MCP_PLATFORM_READ`), `pages/plateforme/llm-platform.component.ts` (adresse et étapes, `ds-page-header`), route ouverte au `MODERATOR` sans le réglage du fournisseur
- Test: `mcp/PlatformMcpBackendE2ETest.java`

**Interfaces:** `a_traiter`, `verifications`, `annonces_signalees` (`SUPER_ADMIN`, `MODERATOR`) ; `agences`, `journal` (`SUPER_ADMIN`), comme les contrôleurs de la console.

- [ ] **Step 1 : Tests qui échouent** : `agencyAdminIsRefused` ; `moderatorSeesOnlyHisThreeTools` (EX-MCP-011) ; `everyCallIsInTheJournalWithoutItsContent` (CA-MCP-004) ; `noToolReadsAgencyBusinessData` ; `agencyConnectionTokenIsRefused` ; `platformTokenOpensNothingElse`.
- [ ] **Step 2 : Lancer** : FAIL. **Step 3 : Implémenter**. **Step 4 :** PASS, plus `PlatformActionBackendE2ETest`.
- [ ] **Step 5 : Commit** `feat(mcp): consultation de la console depuis un assistant (SF-29, lot 4)`

---

### Task 9 : Bout en bout

- [ ] **Step 1 :** parcours Playwright : l'administrateur active Claude, l'agent voit l'adresse, l'accès est retiré ; axe clair et sombre.
- [ ] **Step 2 :** suites complètes : unitaires, H2, **PostgreSQL**, brain, `npm test`.
- [ ] **Step 3 :** recette avec de vrais comptes : Claude, Claude Code, ChatGPT (si Task 1 l'a permis) : « mes relances du jour », « crée une tâche », retrait de l'accès, puis nouvel appel refusé.
- [ ] **Step 4 :** CLAUDE.md, inventaire des écrans, statuts de la spec. Commit.

## Avant la production

- `keycloak-data-to-volume.sh` avant toute recréation de Keycloak, puis `keycloak-realm-hardening.sh`.
- Cloudflare : laisser passer les serveurs d'Anthropic et d'OpenAI vers `afroware.app` et `identity.afroware.app` (Claude abandonne après 10 s).
- Déclaration CNDP du transfert hors du Maroc.
