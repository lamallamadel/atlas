# Console plateforme, lot 1 — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Donner à l'équipe Atlas un espace `/plateforme` avec un rôle modérateur, un journal de ses actions et la suspension d'une organisation.

**Architecture:** Un package backend `platform/` porte le journal, les organisations et la suspension. Une annotation `@PlatformAction`, posée sur chaque route d'écriture de la plateforme, est lue par un aspect qui ouvre la transaction, exécute l'action et écrit la ligne de journal. La suspension est une date sur `organization`, lue par un intercepteur (accès) et par les lectures publiques (visibilité). Côté Angular, `/plateforme` réutilise `AppLayoutComponent` et les écrans existants.

**Tech Stack:** Spring Boot 4.0.3, Java 25, Flyway, H2 et PostgreSQL 16, Angular 21, Vitest, Playwright. Aucune dépendance ajoutée.

**Spec:** `docs/atlas-immobilier/02_fonctionnel/specs/SF-26_console_plateforme.md`

## Global Constraints

- Branche `feat/console-plateforme-lot1` depuis `master`.
- Migration `V202__Platform_console.sql` dans `db/migration/` : SQL portable H2 et PostgreSQL, sans index partiel. Vérifier d'abord que `V202` est libre en production (`flyway_schema_history`).
- Motif : 3 à 500 caractères après `trim`. Erreurs au format du dépôt : `ResponseStatusException(status, "CODE: phrase en français.")`.
- Le journal ne reçoit jamais le corps d'une requête (R-PLT-03).
- Front : pas de `@angular/material`, jetons `var(--ds-*)`, composants du barrel `design-system`, aucun fichier chargé à la demande nommé `api-*`.
- Commandes backend depuis `backend/`, front depuis `frontend/`. `mvn spotless:apply` avant chaque commit backend.
- Tests de droits avec `asUser(...)` (vraies autorités), pas `jwtAs`.

## Review Focus

1. **Le modérateur n'est membre d'aucune agence** : l'ouverture de `/plateforme/moderation` ne doit déclencher aucun avis « Accès refusé » (bannière d'abonnement, notifications, badges). Test : tâche 6.
2. **Action en échec** : un virement refusé (référence vide) ne laisse ni ligne de journal ni changement. Test : tâche 2.
3. **Organisation suspendue pendant une session ouverte** : la requête suivante est refusée, sans attendre l'expiration du jeton. Test : tâche 4.
4. **Photo d'une annonce masquée** : l'adresse directe de l'image répond 404, pas seulement la fiche. Test : tâche 5.
5. **Aucune organisation suspendue** (cas courant) : une exclusion `NOT IN` sur une liste vide ne doit pas vider le portail. Test : tâche 5.

## Fichiers

| Fichier | Rôle |
|---|---|
| `backend/src/main/resources/db/migration/V202__Platform_console.sql` | Table et colonne |
| `backend/src/main/java/com/example/backend/platform/PlatformJournalEntry.java`, `PlatformJournalRepository.java`, `PlatformJournal.java` | Journal |
| `.../platform/PlatformAction.java`, `PlatformActionAspect.java` | Journalisation des routes |
| `.../platform/PlatformJournalController.java` | Lecture du journal |
| `.../platform/PlatformOrganizationService.java`, `PlatformOrganizationController.java` | Liste, suspension, réactivation |
| `.../platform/SuspendedOrganizations.java`, `SuspensionGuard.java` | Savoir qui est suspendu, refuser l'accès |
| `backend/src/test/java/com/example/backend/platform/*BackendE2ETest.java` | Tests |
| `frontend/src/app/pages/plateforme/plateforme.routes.ts`, `organisations.component.ts`, `journal.component.ts` | Espace et écrans |
| `frontend/src/app/services/platform-api.service.ts` | Appels HTTP |

---

### Task 1: Journal de la plateforme

**Files:**
- Create: migration, `PlatformJournalEntry`, `PlatformJournalRepository`, `PlatformJournal`, `PlatformJournalController`
- Modify: `backend/src/test/java/com/example/backend/security/UnfilteredEntities.java`
- Test: `platform/PlatformJournalBackendE2ETest.java`

**Interfaces:**
- Produces: `void PlatformJournal.record(String action, String orgId, String target, String reason)` (auteur pris dans `CurrentUser`) ; `Page<PlatformJournalEntry> PlatformJournal.search(String orgId, String action, Pageable page)` ; JSON `{id, occurredAt, actorId, actorName, action, orgId, target, reason}`.

- [ ] **Step 1: Écrire les tests qui échouent**

```java
@Test void superAdminReadsNewestFirst()      // record("A_ONE","org-x",null,null) puis ("A_TWO","org-x","12","motif")
    // GET /api/v1/admin/journal?orgId=org-x → 200, content[0].action = "A_TWO", content[0].reason = "motif", totalElements = 2
@Test void filtersByAction()                 // ?orgId=org-x&action=A_ONE → totalElements = 1
@Test void moderatorAndAgencyAdminAreRefused() // asUser(PLATFORM,"m","MODERATOR") → 403 ; asUser(ORG,"a","ADMIN") → 403
```

- [ ] **Step 2: Vérifier l'échec** — `mvn verify -Pbackend-e2e-h2 -Dtest=PlatformJournalBackendE2ETest` → échec de compilation, `PlatformJournal` absent.
- [ ] **Step 3: Écrire `V202__Platform_console.sql`** avec les colonnes, tailles et index de la spec § 6 (`platform_journal` et `organization.suspended_at`).
- [ ] **Step 4: Écrire l'entité et le repository.** `PlatformJournalEntry` n'étend pas `BaseEntity`. Le repository étend `org.springframework.data.repository.Repository`, pas `JpaRepository`, et n'expose que `save` et la recherche : aucune suppression possible (R-PLT-01).
- [ ] **Step 5: Écrire `PlatformJournal` et le contrôleur** (`@RequestMapping("/api/v1/admin/journal")`, `hasRole('SUPER_ADMIN')`, taille de page 50 par défaut, 200 au plus). `record` exige une transaction en cours (`Propagation.MANDATORY`) et coupe `target` à 255 et `reason` à 500.
- [ ] **Step 6: Déclarer l'entité** : `add("PlatformJournalEntry", Kind.PLATFORM, "journal de la plateforme, SUPER_ADMIN");`
- [ ] **Step 7: Vérifier** — même commande avec `-Dtest='PlatformJournalBackendE2ETest,UnfilteredEntitiesInventoryBackendE2ETest'` → succès.
- [ ] **Step 8: Commit** — `feat(plateforme): journal des actions de la plateforme`

### Task 2: Journaliser chaque écriture de la plateforme

**Files:**
- Create: `PlatformAction.java`, `PlatformActionAspect.java`
- Modify: les contrôleurs du tableau ci-dessous
- Test: `platform/PlatformActionBackendE2ETest.java`

**Interfaces:**
- Consumes: `PlatformJournal.record`.
- Produces:

```java
@Target(METHOD) @Retention(RUNTIME)
public @interface PlatformAction {
    String value();              // code écrit dans le journal
    String org() default "";     // expressions SpEL : paramètres par leur nom (#orgId, #body…)
    String target() default "";  // et #result (corps déballé d'une ResponseEntity)
    String reason() default "";
}
```

- [ ] **Step 1: Écrire les tests qui échouent**

```java
@Test void everyPlatformWriteRouteIsJournaled()
    // RequestMappingHandlerMapping : toute route POST/PUT/PATCH/DELETE sous /api/v1/admin/ (sauf
    // /api/v1/admin/organization/settings) ou /api/v1/system/config porte @PlatformAction ; liste des manquantes vide
@Test void paidInvoiceIsJournaled()     // → une ligne INVOICE_PAID, orgId = agence, target = id de la facture, actorId = "super-1"
@Test void refusedPaymentLeavesNoTrace() // reference "" → 400, 0 ligne, facture toujours OPEN
@Test void forbiddenCallLeavesNoTrace()  // asUser(ORG,"a","ADMIN") → 403, 0 ligne
@Test void refusalReasonIsKept()         // refus d'une agence PENDING avec note "RC illisible" → reason = "RC illisible"
```

- [ ] **Step 2: Vérifier l'échec** — `mvn verify -Pbackend-e2e-h2 -Dtest=PlatformActionBackendE2ETest` → échec.
- [ ] **Step 3: Écrire l'aspect** `@Around("@annotation(action)")` : `TransactionTemplate` (REQUIRED) autour de `proceed()` puis de `record(...)`, pour que l'action et sa ligne soient validées ou annulées ensemble. Pas de ligne si la réponse est une `ResponseEntity` non 2xx. Une expression SpEL en erreur doit faire échouer l'appel : une ligne incomplète passerait inaperçue. L'aspect s'exécute après `@PreAuthorize` (ordre par défaut).
- [ ] **Step 4: Annoter les 38 routes existantes**

| Contrôleur | Méthode Java → code (`org` ; `target` ; `reason`) |
|---|---|
| `PlatformBillingController` | `paid` → `INVOICE_PAID` (`#result.orgId()` ; `#id` ; `#body?.reference()`), `complimentary` → `SUBSCRIPTION_COMPLIMENTARY` (`#orgId` ; `#body?.complimentary()`) |
| `AdminAgencyVerificationController` | `verify` → `AGENCY_VERIFICATION` (`#orgId` ; `#body?.verified()` ; `#body?.note()`), `verifyOwner` → `OWNER_VERIFICATION` (`#orgId` ; `#body?.verified()`), `verifyProperty` → `PROPERTY_VERIFICATION` (— ; `#id + ':' + #body?.verified()`) |
| `OwnerModerationController` | `approve` → `LISTING_APPROVED`, `reject` → `LISTING_REJECTED` (— ; `#id` ; `#body?.get('note')`) |
| `MessageQuotaController` | `mode` → `MESSAGE_QUOTA_MODE`, `packs` → `MESSAGE_QUOTA_PACK` (`#orgId`) |
| `WhiteLabelAdminController` | `updateConfig` → `WHITE_LABEL_UPDATED`, `updateSslStatus` → `WHITE_LABEL_SSL` (`#orgId`), `toggleFeature` → `FEATURE_TOGGLED` (`#orgId` ; `#featureKey + ':' + #enabled`) |
| `TenantProvisioningController` | `initiateProvisioning` → `AGENCY_PROVISIONING_STARTED` (`#request['orgId']`), `provisionTenant` → `AGENCY_PROVISIONED` (`#orgId`) |
| `RateLimitController` | `createRateLimit` → `RATE_LIMIT_CREATED` (`#dto.orgId`), `updateRateLimit` → `RATE_LIMIT_UPDATED`, `deleteRateLimit` → `RATE_LIMIT_DELETED`, `resetRateLimitBucketForOrg` → `RATE_LIMIT_RESET` (`#orgId`), `resetRateLimitBucketForIp` → `RATE_LIMIT_IP_RESET` |
| `WhatsAppDiagnosticsController` | `dryRunSend` → `WHATSAPP_DRY_RUN`, `updateQuotaTier` → `WHATSAPP_QUOTA_TIER` (`#orgId` ; `#tier`) |
| `LearningDataController` | `reconcile` → `LEARNING_RECONCILED` |
| `SystemConfigController` | `updateSystemConfigByKey` → `CONFIG_UPDATED` (— ; `#key`), `reloadConfiguration` → `CONFIG_RELOADED`, `updateLegacySystemConfig` → `CONFIG_LEGACY_UPDATED`, `updateNetworkSettings` → `CONFIG_NETWORK_UPDATED`, `updateSecuritySettings` → `CONFIG_SECURITY_UPDATED`, `updatePerformanceSettings` → `CONFIG_PERFORMANCE_UPDATED`, `resetToDefaults` → `CONFIG_RESET` |
| `ReferralAdminController` | `declare` → `REFERRAL_DECLARED`, `link` → `REFERRAL_LINKED`, `validate` → `REFERRAL_VALIDATED`, `reject` → `REFERRAL_REJECTED`, `createPartner` → `PARTNER_CREATED`, `updatePartner` → `PARTNER_UPDATED`, `reclaim` → `REWARD_RECLAIMED`, `prepare` → `PAYOUTS_PREPARED`, `paid` → `PAYOUT_PAID` (`target` = `#id` quand la route en a un ; `reason` = `#body?.motif()` pour `reject` et `reclaim`) |

  `?.` : un corps absent est accepté par certaines de ces routes et doit le rester. Ne jamais journaler une adresse IP ni une valeur de configuration.
- [ ] **Step 5: Vérifier** — `-Dtest='PlatformActionBackendE2ETest,BillingBackendE2ETest,AgencyVerificationBackendE2ETest,TenantIsolationSweepBackendE2ETest'` → succès, puis les tests de parrainage et de configuration système.
- [ ] **Step 6: Commit** — `feat(plateforme): chaque écriture de la plateforme est journalisée`

### Task 3: Rôle MODERATOR

**Files:**
- Modify: `AdminAgencyVerificationController.java`, `OwnerModerationController.java`, `SubscriptionGuard.java`, `infra/keycloak/realm-export.json`
- Modify: `scripts/demo/gen_demo_seed.py`, puis régénérer `demo-seed.sql` et `demo-accounts.ts`
- Test: `platform/ModeratorRightsBackendE2ETest.java`

**Interfaces:**
- Produces: rôle de realm `MODERATOR` → `ROLE_MODERATOR` (cas `default` de `SecurityConfig.toAuthorities`, rien à y changer) ; compte de démo `demo-moderateur`, organisation `DEMO-PLATFORM`, rôle `MODERATOR` seul.

- [ ] **Step 1: Écrire les tests qui échouent**

```java
@Test void moderatorOpensVerificationAndModerationOnly()
    // asUser(PLATFORM,"mod-1","MODERATOR") : GET verifications/agencies, verifications/properties,
    // moderation/owner-annonces → 200 ; toutes les autres routes GET sous /api/v1/admin/
    // (lues de Spring, hors organization/settings) et GET /api/v1/system/config → jamais 2xx
@Test void moderatorVerifiesAnAgency()  // PUT agencies/{org}/verification {verified:true} → 200, ligne AGENCY_VERIFICATION de "mod-1"
@Test void moderatorActsOnlyInItsOwnOrganization() // X-Org-Id d'une agence → 403 ORG_MISMATCH
```

- [ ] **Step 2: Vérifier l'échec** — 403 sur les trois premières lectures.
- [ ] **Step 3: Ouvrir les deux contrôleurs** : `hasAnyRole('SUPER_ADMIN','MODERATOR')` sur la classe ; `/marketplace/liquidity` garde `hasRole('SUPER_ADMIN')` sur la méthode. Ajouter `MODERATOR` aux rôles exemptés de `SubscriptionGuard`.
- [ ] **Step 4: Ajouter au realm** `SUPER_ADMIN` (« Équipe Atlas : administration de la plateforme ») et `MODERATOR` (« Équipe Atlas : vérifications et modération »). Ajouter le compte de démo dans le script et régénérer.
- [ ] **Step 5: Vérifier** — `-Dtest='ModeratorRightsBackendE2ETest,TenantIsolationSweepBackendE2ETest'` → succès.
- [ ] **Step 6: Commit** — `feat(plateforme): rôle modérateur`

### Task 4: Suspendre une organisation et fermer son accès

**Files:**
- Create: `SuspendedOrganizations.java`, `SuspensionGuard.java`, `PlatformOrganizationService.java`, `PlatformOrganizationController.java`
- Modify: `OrganizationEntity.java` (`LocalDateTime suspendedAt`, `boolean isSuspended()`), `OrganizationRepository.java`, `WebConfig.java`
- Test: `platform/OrganizationSuspensionBackendE2ETest.java`

**Interfaces:**
- Consumes: `@PlatformAction` ; `asUser`.
- Produces: `boolean SuspendedOrganizations.isSuspended(String orgId)` (`false` si `null`) ; `Set<String> SuspendedOrganizations.orgIds()` ; `record OrganizationRow(String orgId, String name, String type, String city, boolean verified, LocalDateTime createdAt, LocalDateTime suspendedAt)` ; `record ReasonRequest(String reason)` ; codes `ORG_SUSPENDED` et `ORG_REACTIVATED`.

- [ ] **Step 1: Écrire les tests qui échouent**

```java
@Test void suspendedMembersAreRefusedAtOnce()
    // GET /api/v1/dossiers → 200 ; POST …/suspend {reason:"Fraude présumée"} → 200 ;
    // même jeton : GET /api/v1/dossiers → 403, code ORG_SUSPENDED, et la réponse ne contient pas "Fraude" ; GET /api/v1/me → 200
@Test void suspendedOwnerAndApiKeyAreRefused()  // /api/v1/owner/** et /api/public/v1/** → 403 ORG_SUSPENDED
@Test void reactivationRestoresAccess()         // POST …/reactivate → GET /api/v1/dossiers → 200
@Test void reasonIsRequired()                   // "", "  ", "ab" et 501 caractères → 400 REASON_REQUIRED, suspendedAt null
@Test void conflictsAndProtections()            // 2e suspension → 409 ALREADY_SUSPENDED ; réactiver une active → 409 NOT_SUSPENDED ;
    // type PLATFORM et organisation de l'auteur → 409 ORG_PROTECTED ; inconnue → 404 ORG_NOT_FOUND
@Test void otherAgenciesAndSuperAdminAreUntouched()
@Test void listFiltersSuspended()               // GET /api/v1/admin/organizations?suspended=true → seulement elle ; ?q= cherche nom et orgId
@Test void journalKeepsBothDecisions()          // ORG_SUSPENDED puis ORG_REACTIVATED, avec leurs motifs
```

- [ ] **Step 2: Vérifier l'échec** — `mvn verify -Pbackend-e2e-h2 -Dtest=OrganizationSuspensionBackendE2ETest`.
- [ ] **Step 3: Écrire `SuspendedOrganizations`**, requête directe à chaque appel, sans cache : une suspension doit agir tout de suite sur toutes les instances.
- [ ] **Step 4: Écrire `SuspensionGuard`** (`HandlerInterceptor`), enregistré dans `WebConfig` juste après `HibernateFilterInterceptor` et avant `SubscriptionGuard`, même ordre. Il s'applique à `/api/**` avec l'agence de `TenantContext`. Exclus : `/api/v1/portal/`, `/api/v1/webhooks/`, `/api/v1/public/`, `/api/v1/auth/`, `/api/v1/admin/`, `GET /api/v1/me`, et les rôles `SUPER_ADMIN` et `MODERATOR`. Réponse `application/problem+json` comme `HibernateFilterInterceptor.writeRefusal`, code `ORG_SUSPENDED`, détail « Le compte de votre organisation est suspendu. Contactez l'équipe Atlas. »
- [ ] **Step 5: Écrire le service et le contrôleur** (`/api/v1/admin/organizations`, routes et erreurs de la spec § 8, `@PlatformAction("ORG_SUSPENDED")` et `("ORG_REACTIVATED")` avec `org="#orgId"`, `reason="#body.reason()"`).
- [ ] **Step 6: Vérifier** — ajouter `BillingBackendE2ETest,PlatformActionBackendE2ETest,TenantIsolationSweepBackendE2ETest` à `-Dtest` → succès.
- [ ] **Step 7: Commit** — `feat(plateforme): suspendre et réactiver une organisation`

### Task 5: Retirer une organisation suspendue du portail et des envois

**Files:**
- Modify: `AnnonceService.java`, `PublicLeadService.java`, `AnnonceMediaService.java`, `ProgramPublicService.java`, `PortalAgencyController.java`, `FeedPublicationService.java`, `AgencyDirectoryService.java`, `ListingVerificationService.java`, `OutboundJobWorker.java`
- Test: `platform/SuspendedVisibilityBackendE2ETest.java`

**Interfaces:**
- Consumes: `SuspendedOrganizations.isSuspended`, `orgIds`.

- [ ] **Step 1: Écrire les tests qui échouent.** Deux agences A et B, chacune avec une annonce publiée avec photo et un programme publié ; A a un flux Mubawab et un message en file.

```java
@Test void portalIsFullWhenNobodyIsSuspended()  // GET /api/v1/portal/annonces contient A et B
@Test void suspendedAgencyLeavesThePortal()
    // recherche, /annonces/{id}, /annonces/{id}/media/{m}, demande de contact, créneaux de visite, programmes,
    // page et logo d'agence, flux XML de A : absents ou 404 ; B inchangée
@Test void suspendedAgencyLeavesTheMandateMarketplace() // AgencyDirectoryService.isVerified(A) == false, organization.verified reste true
@Test void queuedMessageFailsWithoutRetry()     // processMessage → échec ORG_SUSPENDED, aucun appel au fournisseur, pas de nouvel essai
@Test void reactivationBringsEverythingBack()   // mêmes adresses → 200, annonce toujours PUBLISHED, message toujours en échec
```

- [ ] **Step 2: Vérifier l'échec.**
- [ ] **Step 3: Filtrer les lectures publiques**, sans changer aucun statut :
  - `AnnonceService.findAll` : quand `portal != null`, exclure `orgIds()` ; n'ajouter la condition que si l'ensemble n'est pas vide. Couvre aussi les alertes (`PortalAlertService.newMatches`).
  - `PublicLeadService.findPublicAnnonce` : filtrer sur l'agence. Couvre la fiche, le contact, les signalements et les visites. Laisser `isPubliclyVisible` tel quel : l'espace client l'utilise (R-PLT-09).
  - `AnnonceMediaService.openPublicContent`, `ProgramPublicService.listPublished` et `published`, `PortalAgencyController.page` et `logo`, `FeedPublicationService.read`, `ListingVerificationService` : comme un contenu inexistant.
  - `AgencyDirectoryService.isVerified` : faux si suspendue.
- [ ] **Step 4: Arrêter les envois** au début de `OutboundJobWorker.processMessage` : passer par `handleFailure` avec `ORG_SUSPENDED` et `retryable = false`.
- [ ] **Step 5: Vérifier** — la classe, puis `-Dtest='*Portal*BackendE2ETest,OutboundWorkerTenantTest,*Mandate*BackendE2ETest'` → succès.
- [ ] **Step 6: Commit** — `feat(plateforme): une organisation suspendue quitte le portail et les envois`

  Limite acceptée : une ville ou une catégorie peut rester dans les filtres du portail, et les chiffres agrégés (carte des prix, vue d'ensemble) comptent encore ces annonces.

### Task 6: Espace `/plateforme` et droits à l'écran

**Files:**
- Create: `pages/plateforme/plateforme.routes.ts`
- Modify: `app.routes.ts`, `layout/navigation.ts`, `layout/navigation.spec.ts`, `pages/login/demo-token.ts` et son spec, `interceptors/correlation-id.interceptor.ts`, `pages/access-denied/access-denied.component.ts` et son spec, `e2e/parcours/08-admin-abonnement-virement.spec.ts`
- Modify si besoin : `layout/app-layout/app-layout.component.html`, bannière d'abonnement

**Interfaces:**
- Produces: `PLATEFORME_ROUTES: Routes` ; `NavContext.moderator: boolean` ; motif `raison=suspendue` sur `/access-denied`.

- [ ] **Step 1: Écrire les tests Vitest qui échouent**

```ts
it('montre au modérateur la modération seulement')
  // base avec agencyMember:false, moderator:true → groupe « plateforme » = ['moderation'] ; ni 'organisations' ni 'journal'
it('montre toute la plateforme au super administrateur')
  // contient 'moderation','organisations','zones','usage-agences','abonnements','journal' ; toutes les routes commencent par '/plateforme/'
it('envoie le modérateur et le super-admin vers /plateforme/moderation')   // demoLanding
it('ORG_SUSPENDED ouvre /access-denied?raison=suspendue')                  // intercepteur, une seule navigation
it('explique la suspension')  // titre et texte exacts de la spec § 9, pas de bouton vers l'espace de travail
```

- [ ] **Step 2: Vérifier l'échec** — `npx ng test --watch=false --include 'src/app/layout/**/*.spec.ts'`.
- [ ] **Step 3: Déclarer l'espace** : route `plateforme`, `AppLayoutComponent`, `canActivate: [AuthGuard, RoleGuard]`, rôles `['SUPER_ADMIN','MODERATOR']` ; enfant vide redirigé vers `moderation` ; les enfants autres que `moderation` exigent `SUPER_ADMIN`. Remplacer les cinq routes `/pro/...` par des redirections vers `/plateforme/...` et mettre à jour `NAV_GROUPS`.
- [ ] **Step 4: Couper les appels réservés aux agences** quand le compte n'est pas membre d'une agence (`agencyMember` faux) : bannière d'abonnement, badges, modules.
- [ ] **Step 5: Vérifier** — tests Vitest des fichiers touchés, `npm run lint`, `npm run build` → succès.
- [ ] **Step 6: Commit** — `feat(plateforme): espace /plateforme et accès du modérateur`

### Task 7: Écrans Organisations et Journal, parcours et documentation

**Files:**
- Create: `services/platform-api.service.ts`, `pages/plateforme/organisations.component.ts`, `pages/plateforme/journal.component.ts`, leurs specs, `e2e/parcours/19-plateforme-suspension.spec.ts`
- Modify: `plateforme.routes.ts`, `navigation.ts`
- Modify docs: `10_rbac_permissions.md`, `09b_index_api.md`, `10b_dictionnaire_tables.md`, `19_inventaire_ecrans.md`, `specs/README.md` (ligne SF-26), `02_backlog_mvp_execution.md`, `CHANGELOG.md`, `CLAUDE.md`

**Interfaces:**
- Consumes: API des tâches 1 et 4.
- Produces: `PlatformApiService.organizations(filter)`, `.suspend(orgId, reason)`, `.reactivate(orgId, reason)`, `.journal(filter)`.

- [ ] **Step 1: Écrire les tests Vitest qui échouent**

```ts
it('refuse de suspendre sans motif')     // bouton Confirmer → « Indiquez un motif de 3 caractères au moins. », aucun appel HTTP
it('suspend puis affiche l’état renvoyé') // badge « Suspendue », action « Réactiver »
it('affiche un libellé français pour chaque action du journal, et le code brut s’il est inconnu')
it('montre un état vide et un état d’erreur avec « Réessayer »')
```

- [ ] **Step 2: Écrire les écrans.** Organisations : recherche, filtre « Suspendues », colonnes nom, type, ville, vérifiée, créée le, état ; le dialogue de suspension dit ce qui se passe (« Ses membres perdent l'accès, ses annonces quittent le portail et ses messages ne partent plus. L'abonnement n'est pas modifié. »). Journal : date, auteur, action, organisation, objet, motif.
- [ ] **Step 3: Écrire le parcours Playwright 19** avec `agenceNeuve` : annonce visible sur le portail ; le super-admin suspend avec motif ; l'administrateur de l'agence arrive sur la page de suspension ; l'annonce répond 404 ; le journal montre la ligne ; réactivation ; l'annonce est de nouveau visible. Puis `demo-moderateur` ouvre `/plateforme/moderation` sans aucun avis « Accès refusé ». `sansViolationAxe` sur chaque écran final.
- [ ] **Step 4: Mettre à jour la documentation** listée, l'entrée `SF-26` et les lots livrés.
- [ ] **Step 5: Vérification complète** — `mvn spotless:check`, `mvn test`, `mvn verify -Pbackend-e2e-h2`, `mvn verify -Pbackend-e2e-postgres`, `python3 scripts/tests/untested_routes.py --check` ; `npm run lint`, `npm run lint:ds-scss -- --fail`, `npm test`, `npm run build`, `npm run e2e` → tout passe.
- [ ] **Step 6: Commit** — `feat(plateforme): écrans Organisations et Journal`

## Mise en production

1. Vérifier la version Flyway, puis appliquer `V202`.
2. Créer les rôles `SUPER_ADMIN` et `MODERATOR` dans le realm de production s'ils manquent (l'export du dépôt ne modifie pas un realm existant), avec un second facteur pour ces comptes. Comme tout compte sauf `SUPER_ADMIN`, un modérateur doit porter l'attribut `orgId` : celui de l'organisation de la plateforme.
3. Retour arrière : l'ancienne version ignore la colonne et la table ; réactiver d'abord les organisations suspendues, car elle ne les bloquerait plus.
