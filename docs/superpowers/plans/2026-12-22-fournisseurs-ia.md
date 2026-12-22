# Fournisseurs d'IA par agence et par plateforme : plan d'implémentation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Une agence peut remplacer le fournisseur de modèle qui sert Atlas IA (Anthropic, OpenAI, ou service compatible OpenAI) par sa propre clé ; la plateforme règle le défaut. Une clé n'est enregistrée qu'après un test réussi et n'est jamais renvoyée.

**Architecture:** Le backend garde la configuration (`llm_provider_config`, clé chiffrée par `EncryptedStringConverter`) et résout le fournisseur d'une agence : sa ligne, sinon la ligne plateforme, sinon les variables du serveur (comportement actuel). Il transmet la sélection au brain dans des en-têtes internes à chaque appel. Le brain n'a aucun état : un module de contexte lit ces en-têtes pour la seule durée de la requête, et ne bascule jamais sur une autre clé quand une sélection est donnée.

**Tech Stack:** Spring Boot 4 / Java 25 (backend, JPA, Jasypt, RestTemplate), FastAPI + pytest (brain), Angular 21 + design system (frontend), Playwright (parcours).

**Spec:** `docs/atlas-immobilier/02_fonctionnel/specs/SF-29_mcp_et_fournisseurs_ia.md` (§ 4.3, § 5 R-MCP-05/06/07, § 6, § 8, § 9, § 10, D-MCP-04/05). La connexion MCP (§ 4.1, § 4.2) n'est pas dans ce plan : elle attend la fusion de SF-28.

## Global Constraints

- Migration : `V219__Llm_provider_config.sql` (V218 est la plus haute sur `master` ; vérifier à la fusion, car `feat/oauth-applications` réserve aussi V219).
- Portable H2/PostgreSQL : SQL standard, pas de `ON CONFLICT`, pas d'index partiel dans `migration/`.
- Aucune clé dans une réponse, un journal, une URL ou un message d'erreur, y compris dans le texte d'une exception du fournisseur.
- Adresse de fournisseur compatible : https uniquement, réseau interne refusé (`WebhookTargets`).
- Écritures agence : bouton avec `appWriteAction` ; côté serveur, 402 en lecture seule (`SubscriptionGuard` s'applique déjà aux routes `/api/v1/**` non exemptées).
- Pages de la section : `class="pro-page ds-form-stack"`, `ds-page-header`, couleurs `var(--ds-*)` uniquement.
- Libellés et messages d'erreur en français.

## Review Focus

1. Clé de l'agence invalide ou expirée : l'assistant et les fonctions de texte répondent indisponible, sans basculer sur la clé d'Atlas, et les administrateurs sont prévenus. Test : Task 4 (`LlmProviderResolverTest.agencyKeyFailureNeverFallsBack`) et Task 6 (`ai_override_no_fallback`).
2. Clé collée avec espaces ou retour à la ligne : elle est nettoyée avant le test et l'enregistrement, et n'échoue pas en 401 silencieux. Test : Task 4 (`LlmProviderServiceTest.trimsPastedKey`).
3. Adresse compatible vers `localhost`, une IP privée, ou une redirection : refusée avant tout appel. Test : Task 4 (`LlmProviderServiceTest.refusesInternalAddress`) et Task 2 (`test_override_refuses_http_base_url`).
4. Modèle inconnu chez le fournisseur : le test échoue en français, rien n'est enregistré, l'ancienne configuration reste. Test : Task 4 (`LlmProviderServiceTest.failedCheckKeepsPreviousConfig`).
5. Retour au défaut pendant une tâche programmée en cours : l'appel déjà parti finit avec son fournisseur, le suivant prend le défaut ; aucun doublon ni perte. Test : Task 5 (`AssistantSchedulesLlmTest.switchBackMidRunKeepsRun`).

## File Structure

Backend (`backend/src/main/java/com/example/backend/llm/`, nouveau paquet) :
- `LlmProviderConfig.java` : entité `llm_provider_config`, une ligne par agence, une ligne `org_id = 'PLATFORM'`.
- `LlmProviderConfigRepository.java` : `findByOrgId(String)`.
- `LlmProvider.java` : enum `ANTHROPIC`, `OPENAI`, `OPENAI_COMPATIBLE`.
- `LlmSelection.java` : record `(provider, model, baseUrl, apiKey, ownedByAgency)`.
- `LlmProviderResolver.java` : résout la sélection d'une agence (ordre agence, plateforme, serveur).
- `LlmProviderService.java` : test, enregistrement, retour au défaut, DTO sans clé.
- `LlmProviderCheckClient.java` : appel `POST /api/llm/check` du brain.
- `LlmProviderController.java` (agence, `/api/v1/integrations/llm/agency`) et `LlmPlatformController.java` (`/api/v1/admin/llm/platform`, `@PlatformAction`).
- `LlmBrainHeaders.java` : pose les en-têtes `X-LLM-Provider`, `X-LLM-Model`, `X-LLM-Base-Url`, `X-LLM-Api-Key`, seulement si une sélection existe.

Backend (modifiés) : `brain/BrainClientService.java`, `assistant/AssistantBrainClient.java`, `brain/BrainVisionClient.java` (un paramètre `orgId` de plus, ou lecture de `TenantContext` pour les appels de requête ; les tâches de fond passent l'agence explicitement), `assistant/AssistantSettings.java` (`requireQuota` ignoré si l'agence a sa clé).

Brain (`brain/llm_override.py`, nouveau) : contexte par requête (`contextvars`), dépendance FastAPI qui lit les en-têtes, `current()`, `engine_names()`. Modifiés : `claude_client.py` (`enabled()`, `_client()`, modèle), `cerebras_client.py`, `assistant/turn.py` (`engine()`, `_openai_like`), `document/clauses.py`, `match/extract.py`, `match/pitch.py`, `vision/providers.py` (sélection de moteur). `main.py` : middleware de nettoyage et route `/api/llm/check` (nouveau fichier `llm_check.py`).

Frontend : `pages/settings/llm-provider-settings.component.ts` + `.html` (onglet *Fournisseur d'IA*, route `/pro/parametres/mcp?onglet=fournisseur` ; la page MCP complète viendra avec SF-28), `services/llm-provider-api.service.ts`, `pages/plateforme/llm-platform.component.ts` (section de `/plateforme/mcp`), `utils/llm-view.ts` (libellés), entrée `journal-actions.ts`.

Tests : `backend/src/test/.../llm/LlmProviderServiceTest.java`, `LlmProviderResolverTest.java`, `LlmProviderBackendE2ETest.java` ; `brain/tests/test_llm_override.py`, `test_llm_check.py` ; `llm-provider-settings.component.spec.ts`.

---

### Task 1 : Table, entité et inscription de la table non filtrée

**Files:**
- Create: `backend/src/main/resources/db/migration/V219__Llm_provider_config.sql`
- Create: `backend/src/main/java/com/example/backend/llm/LlmProvider.java`, `LlmProviderConfig.java`, `LlmProviderConfigRepository.java`
- Modify: `backend/src/test/java/com/example/backend/security/UnfilteredEntities.java` (ajouter `llm_provider_config`, genre « plateforme et agence », protection « lecture par `orgId` explicite dans le service »)

**Interfaces:**
- Produces: `LlmProviderConfig` (`getOrgId()`, `getProvider(): LlmProvider`, `getModel()`, `getBaseUrl()`, `getApiKey()` chiffré, `getVerifiedAt(): LocalDateTime`, `getUpdatedBy()`), `LlmProviderConfigRepository.findByOrgId(String orgId): Optional<LlmProviderConfig>`.

- [ ] **Step 1 : Test d'inventaire qui échoue** — exécuter `UnfilteredEntitiesInventoryBackendE2ETest` après avoir ajouté l'entité sans l'inscrire : il doit échouer, puis passer après l'inscription.
- [ ] **Step 2 : Migration** — colonnes : `id` (identité), `org_id VARCHAR(64) NOT NULL UNIQUE`, `provider VARCHAR(32) NOT NULL`, `model VARCHAR(120) NOT NULL`, `base_url VARCHAR(500)`, `api_key_encrypted TEXT NOT NULL`, `verified_at TIMESTAMP NOT NULL`, `updated_by VARCHAR(120)`, `created_at`, `updated_at`. Pas de `ON CONFLICT`.
- [ ] **Step 3 : Entité** — `@Column(name="api_key_encrypted", columnDefinition="TEXT") @Convert(converter = EncryptedStringConverter.class)`, sans `@Filter`.
- [ ] **Step 4 : Lancer** `mvn -q -Dtest=UnfilteredEntitiesInventoryBackendE2ETest test` : vert.
- [ ] **Step 5 : Commit** `feat(llm): table des fournisseurs d'IA (SF-29, lot 5)`

---

### Task 2 : Brain, contexte par requête et sélection sans repli

**Files:**
- Create: `brain/llm_override.py`
- Modify: `brain/claude_client.py`, `brain/cerebras_client.py`, `brain/assistant/turn.py`, `brain/document/clauses.py`, `brain/match/extract.py`, `brain/match/pitch.py`, `brain/vision/providers.py`
- Test: `brain/tests/test_llm_override.py`

**Interfaces:**
- Produces: `@dataclass(frozen=True) class Override: provider: str; model: str | None; base_url: str | None; api_key: str` ; `current() -> Override | None` ; `header_dependency(request) -> None` (remplit le contexte, le remet à vide à la fin de la requête) ; `engines_enabled()` de chaque module consulte d'abord `current()`.

- [ ] **Step 1 : Test qui échoue** — `test_override_selects_only_that_engine` : avec `Override("anthropic", ...)`, `turn.engine()` vaut `"anthropic"` même si `settings.openai_enabled=True`. `test_override_no_fallback_when_engine_fails` : `claude_client` appelé avec override dont l'appel lève une erreur → `LlmUnavailable`, et `openai` n'est jamais appelé (mock). `test_override_refuses_http_base_url` : `base_url="http://x"` → 400 `LLM_BASE_URL_REFUSED` sur `/api/llm/check`. `test_headers_never_logged` : `caplog` ne contient pas la clé après une requête.
- [ ] **Step 2 : Lancer** `pytest brain/tests/test_llm_override.py -v` : FAIL (module absent).
- [ ] **Step 3 : Implémenter `llm_override.py`** — les en-têtes `X-LLM-*` sont lus ; la clé n'est jamais écrite dans un message d'erreur (remplacée par `***` dans toute exception re-levée). Adresse compatible validée : https, pas d'IP privée (`ipaddress`), refusée sinon.
- [ ] **Step 4 : Brancher chaque moteur** — `engine()` / `engines_enabled()` retournent `[override.provider]` quand un override existe, sans regarder `settings.*_enabled`. `claude_client._client()` prend `current().api_key` ; le modèle est `override.model or settings.anthropic_model`. `turn._openai_like` pour `openai_compatible` utilise `base_url` et la clé de l'override.
- [ ] **Step 5 : Lancer** `pytest brain/tests -v` : tout passe (les tests existants ne posent pas d'en-tête, donc le comportement est inchangé).
- [ ] **Step 6 : Commit** `feat(brain): sélection du fournisseur par requête, sans repli (SF-29, lot 5)`

---

### Task 3 : Brain, route de test d'un fournisseur

**Files:**
- Create: `brain/llm_check.py` (routeur `POST /api/llm/check`, protégé par `verify_api_key`)
- Modify: `brain/main.py` (inclure le routeur ; `/health` inchangé)
- Test: `brain/tests/test_llm_check.py`

**Interfaces:**
- Consumes: en-têtes `X-LLM-*` (Task 2).
- Produces: `POST /api/llm/check` → `200 {"ok": true, "model": "..."}` ou `422 {"code": "LLM_MODEL_REFUSED" | "LLM_KEY_REFUSED" | "LLM_UNAVAILABLE", "message": "..."}`. Message en français, sans clé.

- [ ] **Step 1 : Test qui échoue** — `test_check_ok_with_mocked_engine` (fausse réponse du moteur → 200) ; `test_check_bad_key_maps_to_key_refused` (401 du fournisseur → `LLM_KEY_REFUSED`) ; `test_check_unknown_model_maps_to_model_refused` (404 → `LLM_MODEL_REFUSED`) ; `test_check_message_never_contains_key` (la clé n'apparaît dans aucune réponse).
- [ ] **Step 2 : Lancer** `pytest brain/tests/test_llm_check.py -v` : FAIL.
- [ ] **Step 3 : Implémenter** — un appel minimal (un message « ping », `max_tokens` = 5) passant par le même moteur que la production ; traduire les statuts HTTP du SDK en codes ci-dessus.
- [ ] **Step 4 : Lancer** les tests : PASS.
- [ ] **Step 5 : Commit** `feat(brain): test d'un fournisseur d'IA (SF-29, lot 5)`

---

### Task 4 : Backend, résolution, test et enregistrement

**Files:**
- Create: `backend/src/main/java/com/example/backend/llm/LlmSelection.java`, `LlmProviderResolver.java`, `LlmProviderService.java`, `LlmProviderCheckClient.java`, `LlmBrainHeaders.java`
- Test: `backend/src/test/java/com/example/backend/llm/LlmProviderServiceTest.java`, `LlmProviderResolverTest.java`

**Interfaces:**
- `LlmProviderResolver.resolve(String orgId): Optional<LlmSelection>` : ligne de l'agence si présente, sinon ligne `PLATFORM`, sinon `Optional.empty()` (le brain garde ses variables).
- `LlmProviderService.save(String orgId, String actor, SaveRequest req): LlmProviderView` (`SaveRequest(LlmProvider provider, String model, String baseUrl, String apiKey)`) : nettoie la clé, valide l'adresse, appelle `LlmProviderCheckClient.check(selection)`, n'enregistre qu'en cas de succès.
- `LlmProviderService.resetToDefault(String orgId)` : supprime la ligne agence.
- `LlmProviderView(provider, model, baseUrl, verifiedAt, ownedByAgency, hasKey: boolean)` : aucune clé.
- `LlmBrainHeaders.apply(HttpHeaders h, String orgId)` : pose les en-têtes si `resolve` renvoie une sélection ; l'agence est un paramètre (les tâches de fond n'ont pas de `TenantContext`).

- [ ] **Step 1 : Tests qui échouent** — `resolverPrefersAgencyThenPlatformThenEmpty` ; `agencyKeyFailureNeverFallsBack` (ligne agence présente + check du brain qui échoue pour l'appel réel → la sélection reste l'agence, pas la plateforme : tester `resolve` renvoie l'agence) ; `trimsPastedKey` (`"  sk-abc \n"` → enregistré `sk-abc`) ; `refusesInternalAddress` (`http://localhost`, `https://10.0.0.5`, `https://169.254.169.254` → 400 `LLM_BASE_URL_REFUSED` ; le check n'est jamais appelé) ; `failedCheckKeepsPreviousConfig` (check 422 → ligne inchangée, exception `LLM_MODEL_REFUSED`) ; `viewNeverContainsKey` (sérialiser `LlmProviderView` : pas de champ `apiKey`).
- [ ] **Step 2 : Lancer** `mvn -q -Dtest='LlmProvider*Test' test` : FAIL.
- [ ] **Step 3 : Implémenter** — `LlmProviderCheckClient` utilise `RestTemplate` vers `brain.assistant.base-url` + `/api/llm/check` avec `X-API-Key`, délai court (15 s). Erreurs du brain : 422 → 400 avec code ; injoignable → 503 `LLM_UNAVAILABLE`.
- [ ] **Step 4 : Lancer** : PASS.
- [ ] **Step 5 : Commit** `feat(llm): résolution et enregistrement après test (SF-29, lot 5)`

---

### Task 5 : Brancher les appels du brain sur la sélection

**Files:**
- Modify: `backend/src/main/java/com/example/backend/brain/BrainClientService.java`, `assistant/AssistantBrainClient.java`, `brain/BrainVisionClient.java`, `assistant/AssistantSettings.java`, `assistant/AssistantSchedules.java` (tâches de fond : agence explicite)
- Test: `backend/src/test/java/com/example/backend/llm/LlmBrainHeadersTest.java`, `assistant/AssistantSchedulesLlmTest.java`

**Interfaces:**
- Consumes: `LlmBrainHeaders.apply` (Task 4).
- Produces: aucun nouvel objet ; chaque appel au brain reçoit les en-têtes de son agence.

- [ ] **Step 1 : Tests qui échouent** — `headersSentWhenAgencyHasProvider` et `noHeadersWhenNoSelection` (RestTemplate mocké, vérifier `X-LLM-Provider`) ; `customerKeyLiftsMonthlyCap` (agence avec sa clé, quota atteint → pas de 429) ; `switchBackMidRunKeepsRun` (le run en cours garde le fournisseur lu à l'appel ; le suivant lit le défaut).
- [ ] **Step 2 : Lancer** : FAIL.
- [ ] **Step 3 : Implémenter** — `AssistantSettings.requireQuota()` sort tôt si `resolve(orgId)` renvoie une sélection `ownedByAgency`. Dans `AssistantSchedules` et `VisionAnalysisWorker`, passer l'`orgId` de la ligne traitée à `LlmBrainHeaders.apply`.
- [ ] **Step 4 : Lancer** les tests ciblés + `mvn -q -Dtest='Assistant*Test,Brain*Test,Vision*Test' test` : PASS.
- [ ] **Step 5 : Commit** `feat(llm): les appels au brain suivent le fournisseur de l'agence (SF-29, lot 5)`

---

### Task 6 : Routes agence et plateforme, tests de droits

**Files:**
- Create: `backend/src/main/java/com/example/backend/llm/LlmProviderController.java`, `LlmPlatformController.java`
- Modify: `backend/src/main/java/com/example/backend/platform/...` (journal : ajouter le code `LLM_PLATFORM_SET` ; `PlatformActionAspect` s'applique tel quel)
- Test: `backend/src/test/java/com/example/backend/llm/LlmProviderBackendE2ETest.java`
- Modify: `scripts/tests/untested_routes.py --update` (après les tests)

**Interfaces:**
- Agence : `GET /api/v1/integrations/llm/agency` (ADMIN, MANAGER lit) → `LlmProviderView` ou 204 ; `PUT` (ADMIN) → `SaveRequest` ; `DELETE` (ADMIN) → retour au défaut ; `POST .../test` (ADMIN) → check sans enregistrement.
- Plateforme : `GET|PUT /api/v1/admin/llm/platform` (`SUPER_ADMIN`), `@PlatformAction(value = "LLM_PLATFORM_SET", org = "'PLATFORM'")` sur `PUT`, sans clé dans l'expression SpEL.

- [ ] **Step 1 : Tests qui échouent** — `adminSavesAndReadsWithoutKey` ; `managerCannotWrite` (403) ; `agentCannotRead` (403) ; `crossAgencyIsolated` (agence A ne voit pas la ligne de B) ; `readOnlyAgencyGets402OnPut` (`support/AgencyStates`) ; `platformRouteRequiresSuperAdmin` ; `platformPutWritesJournalRow` ; `platformPutWithoutKeyInJournal` (la ligne de journal ne contient pas la clé).
- [ ] **Step 2 : Lancer** `mvn -q -Dtest=LlmProviderBackendE2ETest verify -Pbackend-e2e-h2` : FAIL.
- [ ] **Step 3 : Implémenter** les contrôleurs ; `Idempotency` non requise. Ajouter la route au test de sweep d'isolation (`TenantIsolationSweepBackendE2ETest` le fait automatiquement).
- [ ] **Step 4 : Lancer** `mvn verify -Pbackend-e2e-h2` puis `python scripts/tests/untested_routes.py --check` : PASS.
- [ ] **Step 5 : Commit** `feat(llm): routes agence et plateforme pour le fournisseur d'IA (SF-29, lot 5)`

---

### Task 7 : Écran agence, onglet « Fournisseur d'IA »

**Files:**
- Create: `frontend/src/app/pages/settings/llm-provider-settings.component.ts`, `.html`, `.spec.ts`
- Create: `frontend/src/app/services/llm-provider-api.service.ts`
- Create: `frontend/src/app/utils/llm-view.ts` (libellés : « Anthropic (Claude) », « OpenAI », « Service compatible OpenAI » ; état « Atlas (défaut) » / « Votre clé »)
- Modify: `frontend/src/app/app.routes.ts` (route `parametres/mcp`, `loadComponent` paresseux, redirection vers `?onglet=fournisseur`)

**Interfaces:**
- Consumes: routes de Task 6.
- Produces: `LlmProviderApiService.get()`, `save(req)`, `reset()`, `test(req)` — `Observable`.

- [ ] **Step 1 : Spec qui échoue** — `shows default when no agency row` ; `key field is never prefilled and cleared after save` ; `save button is disabled while test is running` ; `shows the French refusal message from the server` ; `write action is aria-disabled in read-only`.
- [ ] **Step 2 : Lancer** `npx ng test --watch=false --include 'src/app/pages/settings/llm-provider-settings.component.spec.ts'` : FAIL.
- [ ] **Step 3 : Implémenter** — champs : fournisseur (radiogroup), modèle, adresse (affichée seulement pour « compatible »), clé (`type="password"`, `autocomplete="off"`). Bouton « Tester et enregistrer » avec `appWriteAction` ; « Revenir au défaut d'Atlas » avec confirmation. Page : `pro-page ds-form-stack`, `ds-page-header`.
- [ ] **Step 4 : Lancer** le spec : PASS ; `npm run lint` ; `npm run lint:ds-colors` : sans erreur.
- [ ] **Step 5 : Commit** `feat(llm): onglet Fournisseur d'IA dans les paramètres de l'agence (SF-29, lot 6)`

---

### Task 8 : Écran plateforme et journal

**Files:**
- Create: `frontend/src/app/pages/plateforme/llm-platform.component.ts`, `.html`, `.spec.ts`
- Modify: `frontend/src/app/pages/plateforme/plateforme.routes.ts` (route `mcp`, section « Fournisseur d'IA par défaut »)
- Modify: `frontend/src/app/pages/plateforme/journal-actions.ts` (libellé de `LLM_PLATFORM_SET` : « Fournisseur d'IA par défaut changé »)

**Interfaces:**
- Consumes: `GET|PUT /api/v1/admin/llm/platform` (Task 6).

- [ ] **Step 1 : Spec qui échoue** — `MODERATOR sees no edit form` ; `SUPER_ADMIN save shows success` ; `never shows the key after save`.
- [ ] **Step 2 : Lancer** le spec : FAIL.
- [ ] **Step 3 : Implémenter** le composant (même formulaire que Task 7, sans `appWriteAction`, car la plateforme n'est pas facturée).
- [ ] **Step 4 : Lancer** le spec et `npm run lint` : PASS.
- [ ] **Step 5 : Commit** `feat(llm): fournisseur d'IA par défaut dans la console plateforme (SF-29, lot 6)`

---

### Task 9 : Parcours de bout en bout et vérification finale

**Files:**
- Create: `frontend/e2e/parcours/<nn>-fournisseur-ia.spec.ts` (numéro libre à choisir dans `e2e/parcours/`)
- Modify: `docs/atlas-immobilier/03_technique/19_inventaire_ecrans.md` (nouvelles routes)

- [ ] **Step 1 : Parcours** — un admin enregistre une clé de test (faux serveur sur :8096 pattern `faux-brain-clauses.ts`), le test réussit, la clé n'apparaît pas à la relecture (axe sur l'écran final, clair et sombre).
- [ ] **Step 2 : Lancer** `npm run e2e -- --grep fournisseur-ia` : PASS.
- [ ] **Step 3 : Vérification complète** — `mvn verify -Pbackend-e2e-h2 && mvn verify -Pbackend-e2e-postgres` ; `pytest brain/tests`; `npm test`; `python scripts/tests/routes_sans_ecran.py`.
- [ ] **Step 4 : Commit** `test(llm): parcours fournisseur d'IA et inventaire des écrans (SF-29, lot 6)`

---

## Questions ouvertes (à trancher avant Task 4)

- **Alerte aux administrateurs** (EX-IAF-004) : le fichier `AgencyAlert` n'a pas été trouvé comme classe ; l'envoi existe dans `mandate/AgencyAlertSender.java`. À confirmer avant d'écrire l'alerte.
- **Module** : faut-il un `Feature` (`addon.llm_providers`) pour couper la fonction par agence ? Par défaut, non : l'écran est réservé à l'admin.
- **Lecture seule** : une agence en lecture seule peut-elle enregistrer une clé ? Par défaut, non (402), comme les autres écritures.

## Vérification (résumé)

- Backend : `LlmProvider*Test`, `LlmProviderBackendE2ETest` (H2 puis PostgreSQL), inventaire des entités non filtrées, sweep d'isolation, `untested_routes.py --check`.
- Brain : `pytest brain/tests` (sélection sans repli, test de fournisseur, clé absente des journaux).
- Frontend : specs, `npm run lint`, `npm run lint:ds-colors`, parcours Playwright avec axe.
- Manuel : enregistrer une clé de test réelle sur un compte d'essai, puis lancer une fonction d'IA et vérifier dans le journal du brain que l'adresse et le modèle sont les bons, sans la clé.
