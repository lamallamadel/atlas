# Atlas Meeting — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Une agence planifie ses réunions d'équipe, déclare ses absences, se réunit en visio dans Atlas et transforme ses décisions en tâches.

**Architecture:** Un package backend `meetings/` porte absences, réunions, notes et salle. Les règles de conflit restent dans `agenda/AgendaConflicts`, qui apprend à compter réunions et absences. La visio passe par un serveur LiveKit séparé (ADR 0016) que le backend pilote sans SDK ; côté Angular, `livekit-client` est caché derrière un service chargé à la demande, et la salle est assemblée avec les patterns `ds-call-*` déjà livrés.

**Tech Stack:** Spring Boot 4, Java 25, Flyway, H2 et PostgreSQL 16, `jjwt` (déjà présent), Angular 21, Vitest, Playwright, LiveKit server, `livekit-client` 2.26.3 (Apache-2.0, seule dépendance ajoutée).

**Spec:** `docs/atlas-immobilier/02_fonctionnel/specs/SF-32_atlas_meeting.md` ; ADR : `docs/adr/0016-visio-livekit-hebergee.md` ; maquette : `frontend/design-system-source/meeting.html` ; stories : `Pages-Meeting.stories.ts`.

## Global Constraints

- Migration : `V257__Atlas_meeting.sql` dans `db/migration/`, SQL portable H2 et PostgreSQL. Vérifier d'abord le prochain numéro libre, dans le dépôt **et** en production (`flyway_schema_history`).
- Toute entité étend `BaseEntity` et porte `@Filter(name = "orgIdFilter", …)` ; dates `TIMESTAMP WITH TIME ZONE`, entités en `LocalDateTime` ; chaque colonne d'état a son `CHECK`.
- Routes sous `@RequiresFeature(Feature.MODULE_MEETING)` et `@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")`. Erreurs : `ResponseStatusException(status, "CODE: phrase en français.")`, avec les codes de SF-32 § 8.
- Les droits passent par `MeetingAccess` et `AgendaAccess`, jamais par un contrôle de rôle ailleurs.
- 2 à 30 participants ; 15 min à 4 h dans la même journée ; 3 mois à l'avance ; absence de 60 jours au plus, 12 mois à l'avance.
- Les textes affichés sont ceux de SF-32 § 4, mot pour mot.
- Front : pas de `@angular/material`, jetons `var(--ds-*)`, racine `pro-page ds-form-stack`, `ds-page-header`, `appWriteAction` sur chaque bouton d'écriture, `SILENT_HTTP_ERRORS` quand l'écran montre l'erreur.
- Tests de droits avec `asUser(...)`. Un travail de fond n'a pas d'`orgIdFilter` : il passe l'agence explicitement.
- Avant chaque commit : `mvn spotless:apply` (backend), `npm run lint` et `npm run lint:ds-colors` (front). Chaque commit de lot met à jour l'état des exigences dans SF-32.

## Review Focus

- **Deux personnes agissent en même temps** (double clic sur « Ajouter aux tâches », deux « Terminer ») : un seul effet. Tests : tâches 2 et 8.
- **Un membre quitte l'agence avant la réunion** : elle s'ouvre toujours, son nom devient « Ancien membre », il n'entre plus et ses actions restent. Test : tâche 2.
- **Webhook perdu, en double ou dans le désordre** (`participant_left` avant `participant_joined`) : la réunion finit quand même, une seule fois. Test : tâche 6.
- **Rechargement ou deuxième onglet dans la salle** : retour à l'entrée sans allumer la caméra ; LiveKit déconnecte l'onglet précédent, qui le dit. Test : tâche 7.
- **Dossier lié archivé ou réassigné après coup** : la réunion s'ouvre, l'élément est « hors de vos droits ». Test : tâche 2.

## Ordre et dépendances

| Lot (SF-32) | Tâches | Dépend de |
|---|---|---|
| 1 | 1, 2 | — |
| 2 | 3, 4 | Lot 1 |
| 3 | 5, 6 | Lot 1 ; le serveur à commander pour la mise en service, pas pour les tests |
| 4 | 7 | Lots 2 et 3, et le backend des notes (tâche 8, étapes 1 à 4) |
| 5 | 8 | Lot 2 ; possible avant les lots 3 et 4 |
| 6 | 9, 10 | Lots 2 à 5 |

Chaque lot se livre seul, module coupé.

## Fichiers

| Fichier | Rôle |
|---|---|
| `backend/src/main/resources/db/migration/V257__Atlas_meeting.sql` | Six tables de SF-32 § 6 |
| `backend/src/main/java/com/example/backend/meetings/` | |
| `MemberAbsence`, `AbsenceService`, `AbsenceController` | Absences |
| `Meeting`, `MeetingParticipant`, `MeetingAgendaItem`, `MeetingDecision`, `MeetingAction` et leurs `…Repository` | Données |
| `MeetingRules`, `MeetingAccess`, `MeetingLinks`, `MeetingNotices` | Bornes ; qui lit et modifie ; élément lié ; notifications |
| `MeetingService`, `MeetingNotesService`, `MeetingController`, `MeetingJob` | Cycle de vie ; notes et tâches ; routes ; rappels et fins |
| `video/LiveKitTokens`, `video/LiveKitClient`, `video/LiveKitWebhookController`, `MeetingRoomService` | Visio |
| `agenda/AgendaConflicts`, `agenda/AgendaService`, `visits/VisitBookingService` | Créneaux occupés (modifiés) |
| `infra/livekit/` | Serveur de visio |
| `frontend/src/app/services/meetings-api.service.ts` | Appels HTTP et types |
| `frontend/src/app/utils/meeting-view.ts` | Libellés, dates, tri |
| `frontend/src/app/pages/reunions/` | Écrans |

Tests backend dans `backend/src/test/java/com/example/backend/meetings/`.

---

### Task 1: Tables et absences (lot 1)

**Files:**
- Create: la migration ; toutes les entités et `…Repository` du tableau ; `AbsenceService`, `AbsenceController`
- Modify: `entitlement/Feature.java` (`MODULE_MEETING("module.meeting", "Atlas Meeting", true)`), `application.yml` (`atlas.features.off-by-default` : `module.coop_habitat,module.meeting`), `security/MarkedRows.java` (test)
- Test: `AbsenceBackendE2ETest`

**Interfaces:**
- Consumes: `AgendaAccess.requirePlanFor(String)`, `AgendaAccess.canManage(String)`, `AgendaAccess.nameOf(String)`, `AgendaConflicts.lock(String)`, `AgendaConflicts.appointments(org, from, to)`, `CurrentUser.id()`
- Produces:
  - `record AbsenceView(Long id, String userId, String userName, LocalDate startDate, LocalDate endDate, String reason, boolean canRemove)` ; `reason` nul quand il n'est pas lisible
  - `record AbsenceCreated(AbsenceView absence, List<Affected> appointments, List<Affected> meetings)` et `record Affected(Long id, LocalDateTime start, String title)` ; `title` nul si le lecteur n'a pas le droit de le lire
  - `AbsenceService.between(LocalDate, LocalDate): List<AbsenceView>`, `.create(AbsenceRequest): AbsenceCreated`, `.remove(Long): void`
  - `MemberAbsenceRepository.covering(String orgId, Collection<String> users, LocalDate from, LocalDate to): List<MemberAbsence>` (JPQL avec `orgId` explicite)
  - `Feature.MODULE_MEETING`

- [x] **Step 1: Écrire les tests qui échouent**, sur le modèle de `agenda/AgendaBackendE2ETest` (membres simulés par `TeamDirectoryService`)

```java
@Test void agentDeclaresOnlyHisOwnAbsence()          // soi 201 ; pour SALMA 403 "AGENDA_NOT_YOURS"
@Test void managerDeclaresForAgentNotForAdmin()      // agent 201, admin 403
@Test void reasonIsReadByOwnerAndManagementOnly()    // SALMA : $[0].reason doesNotExist ; OMAR et NADIA : "LEAVE"
@Test void healthReasonIsRefused()                   // "SICK" -> 400 "ABSENCE_REASON"
@Test void overlappingAbsenceIsRefused()             // 409 "ABSENCE_OVERLAP" ; jours contigus acceptés
@Test void datesAreBounded()                         // fin < début, 61 jours, début à 13 mois -> 400 "ABSENCE_DATES"
@Test void existingAppointmentIsListedAndKept()      // $.appointments.length() == 1, statut du rendez-vous inchangé
@Test void pastAbsenceStays()                        // DELETE -> 409 "ABSENCE_PAST"
@Test void accountantAndOwnerAreRefused()            // 403
@Test void moduleOffAnswers403()                     // AgencyStates -> "FEATURE_DISABLED"
```

- [x] **Step 2: Lancer** `mvn test -Dtest=AbsenceBackendE2ETest` depuis `backend/`. Attendu : échec de compilation, puis 404.
- [x] **Step 3: Écrire la migration** selon SF-32 § 6 (modèle : `V248__Agenda_block.sql`). Contraintes nommées `ck_<table>_<colonne>` ; `UNIQUE (org_id, id)` sur `meeting` ; les tables filles référencent `(org_id, meeting_id)`.
- [x] **Step 4: Écrire entités, service et contrôleur.** `create` prend `AgendaConflicts.lock(org)` avant de chercher un chevauchement. Aucun champ libre dans `AbsenceRequest(String userId, LocalDate startDate, LocalDate endDate, String reason)`.
- [x] **Step 5: Ajouter les six tables à `MarkedRows`**, puis lancer `mvn test -Dtest='AbsenceBackendE2ETest,UnfilteredEntitiesInventoryBackendE2ETest,TenantIsolationSweepBackendE2ETest,StateChecksBackendE2ETest,DateTimeZoneBackendE2ETest'`. Attendu : tout passe.
- [x] **Step 6: Vérifier le réglage du serveur** : si `ATLAS_FEATURES_OFF_BY_DEFAULT` y est défini, il remplace la valeur du YAML ; noter dans `infra/README.md` d'y ajouter `module.meeting` **avant** le déploiement.
- [x] **Step 7: Commit** `feat(meetings): absences des membres`

---

### Task 2: Réunions (lot 1)

**Files:**
- Create: `MeetingRules`, `MeetingAccess`, `MeetingLinks`, `MeetingNotices`, `MeetingService`, `MeetingController`, `MeetingJob`
- Modify: `invariants/DataInvariants` (test) : une réunion `ENDED` a `ended_at` ; l'hôte est toujours participant
- Test: `MeetingRulesTest`, `MeetingBackendE2ETest`

**Interfaces:**
- Consumes: tâche 1 ; `AgendaConflicts.memberBusy(org, member, start, end, null, null)` ; `TeamDirectoryService.team(orgId)` ; `NotificationService.createInAppNotification(orgId, null, recipient, subject, message, actionUrl)`
- Produces:
  - `record MeetingRequest(String title, LocalDateTime startTime, LocalDateTime endTime, List<String> participants, List<AgendaLine> agenda, String linkedKind, Long linkedId)` et `record AgendaLine(Long id, String title)` ; un point sans `id` est nouveau, un point gardé conserve `done`
  - `record MeetingSummary(Long id, String title, LocalDateTime startTime, LocalDateTime endTime, String status, String hostId, String hostName, int participantCount, String myReply, boolean canEdit, boolean canEnter)`
  - `record MeetingPage(List<MeetingSummary> content, int page, int totalPages, long totalElements, boolean videoReady)`
  - `record MeetingView(MeetingSummary meeting, String joinCode, List<ParticipantView> participants, List<AgendaItemView> agenda, List<DecisionView> decisions, List<ActionView> actions, LinkView link, boolean canNote, boolean videoReady)`
  - `ParticipantView(Long id, String userId, String name, String reply, String attendance)` ; `AgendaItemView(Long id, String title, boolean done)` ; `DecisionView(Long id, String text)` ; `ActionView(Long id, String title, String assigneeId, String assigneeName, LocalDate dueDate, boolean sent, Long taskId)` ; `LinkView(String kind, Long id, String title)` avec `title` nul = hors de vos droits
  - `MeetingAccess.readable(Meeting)`, `.canEdit(Meeting)`, `.canNote(Meeting)`, `.requireReadable(Long id): Meeting` (404), `.requireEdit(Long id): Meeting` (403)
  - `MeetingService.end(Meeting): boolean` : passe à `ENDED` par `UPDATE … WHERE status IN ('PLANNED','LIVE')`, rend faux si c'était déjà fait ; remplit `attendance` seulement si un participant a `joined_at`
  - `MeetingJob.tick(LocalDateTime now)`, appelé chaque minute
  - `interface VideoGateway { boolean ready(); }`, implémentée à la tâche 5 ; d'ici là un bean qui rend faux

- [x] **Step 1: Écrire `MeetingRulesTest`** : 14 min et 4 h 01 → `MEETING_DURATION` ; passage de minuit → `MEETING_DURATION` ; 6 min dans le passé → `MEETING_PAST`, 4 min accepté ; 3 mois et 1 jour → `MEETING_TOO_FAR` ; dimanche 21 h accepté ; 1 et 31 participants → `MEETING_PARTICIPANTS` ; titre vide ou de 121 caractères → `MEETING_TITLE`.
- [x] **Step 2: Écrire `MeetingBackendE2ETest`**

```java
@Test void hostIsAParticipantAndGuestsAreNotified()      // hôte ACCEPTED sans notification, 2 invités PENDING et prévenus
@Test void guestMustBeAnActiveMember()                   // autre agence, désactivé, comptable -> 400, count(meeting) == 0
@Test void availabilitySaysOnlyBusyOrAbsent()            // [{userId, state}] exactement, et la création passe
@Test void onlyHostOrManagementEdits()                   // invité 403 "MEETING_NOT_HOST", non invité 404
@Test void newTimeResetsRepliesNewAgendaDoesNot()        // PENDING + 1 notification ; ordre du jour seul : 0
@Test void guestDeclinesThenAccepts()                    // hôte prévenu ; après la fin 409 "MEETING_CLOSED"
@Test void cancelledMeetingIsFrozen()                    // PUT, reply, cancel -> 409
@Test void liveMeetingComesFirst()
@Test void codeWorksForGuestsOnlyAndIsRateLimited()      // non invité et code faux : même corps 404 ; 11e essai 429
@Test void instantMeetingInvitesActiveTeam()             // startTime ~ maintenant, 30 min
@Test void archivedOrForbiddenLinkKeepsMeetingReadable() // link.title doesNotExist, 200
@Test void formerMemberStaysNamedAsFormer()              // name == "Ancien membre"
@Test void jobRemindsOnceAndEndsUnattendedMeeting()      // tick x2 à -10 min : 1 notification ; fin passée : ENDED, attendance null
@Test void concurrentEndHasOneEffect()                   // end() : true puis false
@Test void otherAgencySeesNothing()                      // toutes les routes 404
```

- [x] **Step 3: Lancer** `mvn test -Dtest='Meeting*Test'`. Attendu : échec.
- [x] **Step 4: Implémenter.** `joinCode` : 8 caractères de `23456789ABCDEFGHJKLMNPQRSTUVWXYZ` tirés par `SecureRandom`, affichés `XXXX-XXXX` ; tirets, espaces et casse ignorés à la saisie. `roomKey` : 32 octets aléatoires en hexadécimal. Essais de code comptés par membre dans un cache Caffeine d'une heure. `MeetingLinks.view` charge l'annonce ou le dossier par son service avec les droits du lecteur et traduit 403 ou 404 en titre nul ; créer un lien vers un élément illisible → 400 `MEETING_LINK`. Les notifications partent après commit.
- [x] **Step 5: Relancer**, puis `python3 scripts/tests/untested_routes.py --check`. Attendu : tout passe, aucune route sans test.
- [x] **Step 6: Commit** `feat(meetings): réunions d'équipe`

**Lot 1 terminé quand** `mvn verify -Pbackend-e2e-h2` et `mvn verify -Pbackend-e2e-postgres` passent.

---

### Task 3: Agenda occupé (lot 2)

**Files:**
- Modify: `agenda/AgendaConflicts.java` (`memberBusy`), `agenda/AgendaService.java`, `visits/VisitBookingService.java` (`busy`, vers la ligne 258)
- Test: `MeetingAgendaBackendE2ETest`

**Interfaces:**
- Produces: `AgendaService.Entry` gagne `Long meetingId` en dernier champ et les sortes `MEETING`, `ABSENCE` ; `MeetingParticipantRepository.busy(String orgId, Collection<String> users, LocalDateTime from, LocalDateTime to): List<Object[]>` (`userId, start, end` ; réunion `PLANNED` ou `LIVE`, réponse différente de `DECLINED`)

- [x] **Step 1: Écrire les tests**

```java
@Test void acceptedMeetingBlocksAppointment()       // 10 h-11 h ; rendez-vous 10 h 30 -> 409 "AGENDA_CONFLICT" ; 11 h -> 201
@Test void declinedOrCancelledMeetingFreesTheSlot() // 201
@Test void absenceBlocksAppointmentAndVisitSlots()  // 409, et aucun créneau ce jour sur /portal/annonces/{id}/visit-slots
@Test void meetingRemovesItsVisitSlot()
@Test void strangerReadsBusyOnly()                  // kind == "BUSY", ni title ni meetingId
@Test void participantReadsTitleAndMeetingId()
@Test void absenceEntryHasNoReason()
@Test void existingAppointmentStillEditableUnderNewMeeting() // changer les notes d'un rendez-vous chevauché : 200
```

- [x] **Step 2: Lancer** `mvn test -Dtest=MeetingAgendaBackendE2ETest`. Attendu : échec.
- [x] **Step 3: Implémenter.** Dans `memberBusy`, deux `SELECT COUNT(*)` avec `org_id` explicite, comme pour `agenda_block`. Une absence couvre `[start_date 00:00, end_date + 1 jour 00:00[`. `AgendaService.between` rend `BUSY` quand `MeetingAccess.readable` est faux.
- [x] **Step 4: Relancer** avec `-Dtest='MeetingAgenda*,Agenda*,Appointment*,Visit*'`. Attendu : tout passe.
- [x] **Step 5: Commit** `feat(agenda): réunions et absences occupent le créneau`

---

### Task 4: Écrans liste, absences, planification, détail (lot 2)

> Fait. Écart : « Rejoindre avec un code » et « Réunion instantanée » passent au lot 4, avec la salle.

**Files:**
- Create: `services/meetings-api.service.ts`, `utils/meeting-view.ts`, `pages/reunions/meetings.component.ts`, `absences-tab.component.ts`, `meeting-form-dialog.component.ts`, `absence-form-dialog.component.ts`, `join-code-dialog.component.ts`, `meeting-lobby.component.ts` (sans caméra à ce stade)
- Modify: `app.routes.ts`, `layout/navigation.ts`, `components/calendar-view.component.ts`, `services/appointment-api.service.ts` (type des lignes d'agenda), `design-system/icons/ds-icon.component.ts` seulement si une icône manque
- Test: un `.spec.ts` par fichier créé ; `navigation.spec.ts`

**Interfaces:**
- Consumes: JSON des tâches 1 à 3
- Produces: `MeetingsApiService` avec `list(view, page)`, `get(id)`, `create(r)`, `instant()`, `update(id, r)`, `cancel(id)`, `reply(id, reply)`, `join(code)`, `availability(start, end, except?)`, `absences(from, to)`, `declareAbsence(r)`, `removeAbsence(id)`, chacune en `Observable` ; types TypeScript du même nom que les records ; `MEETING_FEATURE = 'module.meeting'`

- [x] **Step 1: Écrire les tests** : l'onglet suit `?onglet=` et inversement ; états vide, chargement et erreur avec « Réessayer » ; sans `videoReady`, pas de « Rejoindre » ni de « Réunion instantanée », et l'avis « La visio n'est pas disponible » ; collègue `ABSENT` signalé et formulaire toujours envoyable ; erreur 400 affichée sous son champ, saisie gardée ; motif masqué affiché « Absent » ; l'invité voit « Décliner », l'hôte « Modifier » et « Annuler la réunion » ; menu visible pour un agent avec le module, absent sans le module et pour le comptable.
- [x] **Step 2: Lancer** `npx ng test --watch=false --include 'src/app/pages/reunions/**/*.spec.ts'`. Attendu : échec.
- [x] **Step 3: Implémenter** en reprenant la structure des stories « Pages/Atlas Meeting ». Entrée de menu `{ id: 'reunions', label: 'Atlas Meeting', route: '/pro/reunions', icon: 'video', hint: 'Réunions d’équipe, absences et comptes rendus' }`, après `agenda`. La disponibilité est redemandée 300 ms après un changement d'horaire ; une réponse en retard est ignorée. Agenda : clic sur une ligne `MEETING` → `/pro/reunions/:id`.
- [x] **Step 4: Relancer**, puis `npm run lint && npm run lint:ds-colors && npm run build`. Attendu : tout passe.
- [x] **Step 5: Vérifier à l'écran** (backend `dev,e2e-h2-mock`) en 1280 et 390 px, clair et sombre, comme manager puis agent.
- [x] **Step 6: Commit** `feat(reunions): écrans liste, absences et planification`

---

### Task 5: Serveur LiveKit, jetons et client (lot 3)

**Files:**
- Create: `infra/livekit/docker-compose.yml`, `infra/livekit/livekit.yaml.example`, `infra/livekit/README.md`, `meetings/video/LiveKitTokens.java`, `meetings/video/LiveKitClient.java`
- Modify: `application.yml` (`atlas.video.url|api-key|api-secret` ← `LIVEKIT_URL|LIVEKIT_API_KEY|LIVEKIT_API_SECRET`, vides par défaut), `platform/PlatformSettingsStatus.java` et son libellé dans `pages/plateforme/`
- Test: `LiveKitTokensTest`, `LiveKitClientTest`, `FakeLiveKitServer` (modèle : `accounting/FakeOdooServer`)

**Interfaces:**
- Produces:
  - `LiveKitTokens.participant(String roomKey, Long participantId): String` ; `.server(String roomKey): String` ; `.verifyWebhook(String authorization, byte[] body): boolean`
  - `LiveKitClient implements VideoGateway` : `ready()`, `createRoom(String roomKey)`, `deleteRoom(String roomKey)`, `removeParticipant(String roomKey, Long participantId)`, `muteMicrophone(String roomKey, Long participantId)`, `liveRooms(): Set<String>` ; panne ou délai de 5 s → `VideoUnavailableException`

- [x] **Step 1: Écrire les tests**

```java
@Test void participantTokenOpensOneRoomForFiveMinutes()
// iss = clé, sub = "p42", exp - nbf = 300 s ; video : roomJoin, room, canPublish, canSubscribe, canPublishData,
// canUpdateOwnMetadata (main levée) ; ni roomAdmin, ni roomRecord, ni name, ni email
@Test void webhookNeedsValidSignatureAndBodyHash()   // corps modifié, autre clé, jeton expiré, en-tête absent -> false
@Test void secretShorterThan32BytesIsNotReady()      // jjwt refuse HS256 en dessous : ready() == false, pas d'exception au démarrage
@Test void createRoomSendsTimeoutsAndLimit()         // empty_timeout 600, departure_timeout 600, max_participants 30
@Test void muteFindsMicrophoneTrackOnly()            // GetParticipant puis MutePublishedTrack{muted:true} sur source MICROPHONE
@Test void deletingAnAbsentRoomIsNotAnError()        // Twirp "not_found"
@Test void outageBecomesVideoUnavailable()
```

- [x] **Step 2: Lancer** `mvn test -Dtest='LiveKit*Test'`. Attendu : échec de compilation.
- [x] **Step 3: Implémenter.** Appels `POST {https}/twirp/livekit.RoomService/<Méthode>` en JSON, avec `Authorization: Bearer` ; l'adresse HTTPS se déduit de `LIVEKIT_URL` (`wss://` → `https://`). Webhook : JWT HS256 dans `Authorization`, champ `sha256` égal au SHA-256 du corps en base64, comparaison en temps constant.
- [x] **Step 4: Écrire `infra/livekit/`** selon l'ADR 0016 : image LiveKit à version fixée (jamais `latest`), `port_range_start: 50000`, `port_range_end: 60000`, `tcp_port: 7881`, `stun_servers` et TURN sur notre serveur, `room.auto_create: false`, `webhook.urls: [https://afroware.app/api/v1/webhooks/livekit]`, `token_revocation.enabled: true` à essayer. Proxy TLS par nom de serveur (SNI) sur 443. Le README donne les ports, le DNS hors proxy Cloudflare, le renouvellement des certificats, la mise à jour et l'arrêt. Aucun secret dans le dépôt.
- [x] **Step 5: Relancer** les tests. Attendu : tout passe.
- [x] **Step 6: Commit** `feat(meetings): serveur de visio et jetons`

---

### Task 6: Salle côté serveur et présences (lot 3)

**Files:**
- Create: `MeetingRoomService`, `video/LiveKitWebhookController`
- Modify: `MeetingController`, `MeetingService` (retrait d'un participant, fin), `MeetingJob`, `scripts/tests/routes_sans_ecran.py` si le webhook y est signalé
- Test: `MeetingRoomBackendE2ETest`

**Interfaces:**
- Consumes: `LiveKitTokens`, `LiveKitClient`, `MeetingService.end`, `OrgScope.as`, `OrgScope.unfiltered`
- Produces: `record RoomAccess(String url, String token, List<RoomPerson> participants)`, `record RoomPerson(Long id, String name)` ; `MeetingRoomService.open(Long meetingId): RoomAccess`, `.end(Long meetingId)`, `.mute(Long meetingId, Long participantId)`, `.received(String event, String roomKey, String identity, LocalDateTime at)`

- [x] **Step 1: Écrire les tests** avec `FakeLiveKitServer`

```java
@Test void onlyGuestsEnterEvenAdmins()             // admin non invité 403 "MEETING_NOT_INVITED"
@Test void declinedGuestWhoEntersBecomesAccepted()
@Test void roomOpensTenMinutesBefore()             // -11 min 409 "MEETING_ROOM_CLOSED", -10 min 200, après fin 409
@Test void noServerAnswers503()                    // "VIDEO_UNAVAILABLE", réunion inchangée
@Test void unsignedWebhookChangesNothing()         // 401 ; sans clé 503
@Test void joinMakesMeetingLive()                  // started_at, joined_at
@Test void duplicateAndLateEventsAreHarmless()     // left avant joined, joined deux fois, événement après ENDED
@Test void roomFinishedEndsMeetingAndSetsAttendance() // PRESENT, EXCUSED (décliné), EXCUSED (congé), ABSENT
@Test void lostWebhookIsRecovered()                // salle absente de ListRooms depuis 10 min -> tick la termine
@Test void endForAllDeletesRoom()                  // hôte 200, invité 403
@Test void muteIsForHostAndManagement()            // 204, 403 ; aucune route pour rouvrir
@Test void removedGuestLeavesTheRoom()             // RemoveParticipant reçu
@Test void webhookFindsAgencyByRoomOnly()          // salle inconnue -> 200 sans effet
```

- [x] **Step 2: Lancer** `mvn test -Dtest=MeetingRoomBackendE2ETest`. Attendu : échec.
- [x] **Step 3: Implémenter.** `open` crée la salle puis signe le jeton. Fin pour tous : `MeetingService.end` d'abord, `deleteRoom` après commit ; une panne de visio n'empêche pas la fin et le job supprime la salle ensuite. `joined_at` garde la première entrée, `left_at` la dernière sortie. Le contrôleur lit le corps brut (`byte[]`) avant toute conversion JSON.
- [x] **Step 4: Relancer** ; puis essai réel : serveur LiveKit local en Docker, deux navigateurs, un webhook reçu et vérifié. Noter la version essayée dans `infra/livekit/README.md`.
- [x] **Step 5: Commit** `feat(meetings): salle, fin et présences`

**Avant d'ouvrir le module à une agence :** essai de charge de 30 personnes sur le serveur commandé, essai depuis un réseau qui bloque l'UDP (TURN/TLS), déclaration CNDP complétée.

---

### Task 7: Entrée et salle (lot 4)

**Files:**
- Create: `services/meeting-call.service.ts`, `pages/reunions/meeting-room.component.ts`, `meeting-panel.component.ts`, `meeting-linked-item.component.ts`
- Modify: `package.json` (`livekit-client` 2.26.3, version exacte), `meeting-lobby.component.ts`, `app.routes.ts` (salle hors du layout, avec `AuthGuard`)
- Test: `meeting-call.service.spec.ts`, `meeting-lobby.component.spec.ts`, `meeting-room.component.spec.ts`, `meeting-panel.component.spec.ts`

**Interfaces:**
- Consumes: `POST /{id}/room|end|participants/{pid}/mute`, routes de notes (tâche 8, étapes 1 à 4, à faire avant celle-ci) ; `ds-call-stage`, `ds-participant-tile`, `ds-call-control`
- Produces: `MeetingCallService` avec les signaux `state: 'idle' | 'connecting' | 'connected' | 'reconnecting' | 'closed'`, `closedReason: 'left' | 'ended' | 'elsewhere' | 'removed' | 'lost' | null`, `people: CallPerson[]` (`{id, name, speaking, micOn, cameraOn, handRaised, me}`), `presented: {by, kind, id} | null`, `sharedBy: number | null`, `chat: ChatLine[]`, `notesChanged: number`, et les méthodes `preview()`, `connect(access, {mic, camera})`, `setMic(on)`, `setCamera(on)`, `raiseHand(up)`, `shareScreen(on)`, `present(kind, id)`, `stopPresenting()`, `say(text)`, `announceNotes()`, `leave()`, `attach(personId, element)`

- [x] **Step 1: Lire la documentation de `livekit-client` 2.x** (Room, événements, `setMicrophoneEnabled`, `setScreenShareEnabled`, `localParticipant.setAttributes`, `publishData` avec `topic`, `DisconnectReason`) et corriger ici tout nom qui aurait changé.
- [x] **Step 2: Écrire les tests**, `livekit-client` remplacé par un faux `Room` : import dynamique non appelé avant `preview()` ou `connect()` ; permission refusée → texte de SF-32 et « Entrer sans micro ni caméra » ; aperçu arrêté en quittant l'écran ; nom tiré de `RoomAccess.participants`, jamais du SDK ; message `present` = `{kind, id}` seulement, et message mal formé ignoré ; second partage refusé avec le nom du présentateur ; chat rendu en texte, sans appel HTTP ; `reconnecting` puis `connected` affiche puis retire l'avis ; session ouverte ailleurs → « Vous avez rejoint la réunion dans un autre onglet. » ; ouverture directe de `/salle` → retour à l'entrée ; « Terminer pour tous » absent pour un invité et confirmé pour l'hôte ; pistes et caméra arrêtées à la destruction du composant.
- [x] **Step 3: Lancer** `npx ng test --watch=false --include 'src/app/**/meeting-*.spec.ts'`. Attendu : échec.
- [x] **Step 4: Implémenter.** Sujets du canal de données : `present`, `chat`, `notes`. La main est un attribut `hand` = `1` ou vide. `notes` ne porte rien : à sa réception, l'écran relit `GET /meetings/{id}`. L'élément présenté est chargé par `annonce-api` ou `dossier-api` avec les droits de chacun ; 403 ou 404 → « Élément hors de vos droits ». Sous 1 024 px, le panneau remplace les vignettes.
- [x] **Step 5: Relancer**, puis `npm run lint && npm run build` ; vérifier que `livekit-client` est dans un fichier à part et que le budget initial n'a pas bougé.
- [x] **Step 6: Essai réel** avec le LiveKit local et deux navigateurs : micro, caméra, partage, main, coupure réseau, second onglet. Vérifier que la page servie en production n'a ni `Permissions-Policy: camera=()` ni CSP qui bloque `wss://` : `SecurityConfig` les pose sur les réponses du backend.
- [x] **Step 7: Commit** `feat(reunions): entrée et salle de visio`

**Écarts décidés au lot 4 :** l'entrée est un composant de `/pro/reunions/:id`, pas une route de plus. L'aperçu passe par `getUserMedia` : la bibliothèque ne se charge qu'à « Entrer ». Micro et caméra sont coupés à l'arrivée. La présentation est un attribut `present`, comme la main, pour que qui arrive en retard la voie. Les notes de la salle et du compte rendu partagent `MeetingNotesComponent`.

---

### Task 8: Compte rendu et tâches (lot 5)

**Files:**
- Create: `MeetingNotesService`, `pages/reunions/meeting-report.component.ts`
- Modify: `MeetingController`, `meetings-api.service.ts` (`setDone`, `addDecision`, `removeDecision`, `addAction`, `removeAction`, `sendTasks`), `app.routes.ts`
- Test: `MeetingReportBackendE2ETest`, `meeting-report.component.spec.ts`

**Interfaces:**
- Consumes: `MeetingAccess.canNote`, `TaskService.create(TaskCreateRequest)`
- Produces: `MeetingNotesService.setDone(id, itemId, done)`, `.addDecision(id, text): DecisionView`, `.addAction(id, ActionRequest(title, assigneeId, dueDate)): ActionView`, `.removeDecision`, `.removeAction`, `.sendTasks(id): int`

- [x] **Step 1: Écrire les tests backend**

```java
@Test void presentParticipantNotesWhileLive()       // joined_at non nul et LIVE : 201 ; jamais entré : 403
@Test void onlyHostAndManagementNoteOtherwise()     // PLANNED sans visio et ENDED : hôte 201, invité 403, non invité 404
@Test void actionNeedsAParticipantAndADueDate()     // responsable non participant ou échéance passée -> 400 "MEETING_NOTE"
@Test void eachActionBecomesOneTask()               // created 2, puis 0 ; une action de plus -> 1
@Test void concurrentSendsCreateNoDuplicate()       // deux transactions : 1 tâche par action
@Test void sentActionIsFrozen()                     // DELETE -> 409 "MEETING_ACTION_SENT"
@Test void taskGoesToItsAssigneeWithoutDossier()    // assignedTo, dueDate, description « Action décidée en réunion d'équipe le … » (sans titre, R-MTG-12), dossierId null
@Test void deletedTaskDoesNotReopenAction()         // l'action reste marquée envoyée
```

- [x] **Step 2: Lancer** `mvn test -Dtest=MeetingReportBackendE2ETest`. Attendu : échec.
- [x] **Step 3: Implémenter le backend.** `sendTasks` verrouille la ligne `meeting` (`PESSIMISTIC_WRITE`) avant de lire les actions avec `sent_at` nul : c'est `sent_at` qui dit « envoyée », car `task_id` se vide si la tâche est supprimée (`ON DELETE SET NULL`).
- [x] **Step 4: Relancer.** Attendu : tout passe.
- [x] **Step 5: Écrire les tests puis l'écran** : trois groupes de présences ; `attendance` vide partout → « Présences non relevées » ; textes vides de SF-32 ; bouton « Ajouter 2 actions aux tâches » puis désactivé avec sa raison ; un invité ne voit aucun champ de saisie.
- [x] **Step 6: Lancer** `npx ng test --watch=false --include 'src/app/pages/reunions/**/*.spec.ts' && npm run lint`. Attendu : tout passe.
- [x] **Step 7: Commit** `feat(reunions): compte rendu et actions vers Tâches`

---

### Task 9: Réunion hebdomadaire, Google et Outlook (lot 6)

**Files:**
- Create: `V258__Meeting_series_and_calendar.sql` : `meeting.series_id BIGINT` ; `calendar_event_link.appointment_id` devient facultatif, `meeting_id` ajouté, `CHECK` « un seul des deux »
- Modify: `MeetingService`, `MeetingRequest` (`Integer weeks` en dernier champ, nul ou 2 à 12), `calendar/CalendarSyncService`, `calendar/CalendarEventLink`, `meeting-form-dialog.component.ts`
- Test: `MeetingSeriesBackendE2ETest`, `MeetingCalendarBackendE2ETest` (faux Google de `CalendarSyncBackendE2ETest`)

- [x] **Step 1: Écrire les tests** : 12 semaines → 12 réunions à la même heure, une seule notification par invité ; une occurrence au-delà de 3 mois → 400 `MEETING_TOO_FAR` et rien n'est créé ; annuler la troisième laisse onze réunions ; événement Google créé avec titre et lien vers Atlas, déplacé avec la réunion, retiré si on décline ou annule ; la réunion envoyée ne revient pas comme plage occupée de son propre participant ; les rendez-vous se synchronisent comme avant.
- [x] **Step 2: Lancer** `mvn test -Dtest='MeetingSeries*,MeetingCalendar*,CalendarSync*'`. Attendu : les nouveaux échouent, les anciens passent.
- [x] **Step 3: Implémenter.** L'événement ne porte ni ordre du jour ni liste d'invités : il part chez Google ou Microsoft.
- [x] **Step 4: Relancer** en H2 puis PostgreSQL. Attendu : tout passe.
- [x] **Step 5: Commit** `feat(meetings): réunion hebdomadaire et agendas reliés`

---

### Task 10: Parcours de bout en bout et ouverture (lot 6)

**Files:**
- Create: `frontend/e2e/parcours/42-atlas-meeting.spec.ts`, `frontend/e2e/parcours/faux-livekit.ts` (API Twirp et envoi de webhooks signés)
- Modify: `.github/workflows/frontend-e2e-tests.yml`, `CLAUDE.md` (paragraphe Atlas Meeting, numéros de migration), SF-32 (AS-IS, tests réels), `19_inventaire_ecrans.md`, `scripts/demo/gen_demo_seed.py` (une réunion passée, une à venir et une absence par agence de démo)

- [x] **Step 1: Écrire le parcours** : le manager déclare le congé d'un agent, planifie une réunion avec lui et une collègue, voit « Absent » ; la collègue accepte ; son agenda montre la réunion et un non-invité lit « Occupé » ; entrée sans caméra ; le faux LiveKit envoie les entrées et la fin ; compte rendu avec un présent, un excusé et un absent ; deux actions ajoutées aux tâches, relues par l'API. La liste ne télécharge pas `livekit-client`. `sansViolationAxe` sur les quatre écrans.
- [x] **Step 2: Lancer** `npm run e2e -- --trace off 42-atlas-meeting`. Attendu : passe deux fois de suite sans nettoyage.
- [x] **Step 3: Lancer toute la suite** `./scripts/run-full-test-suite.sh` et `python3 scripts/tests/routes_sans_ecran.py`. Attendu : tout passe, aucune route de réunion sans écran sauf le webhook.
- [x] **Step 4: Commit** `test(reunions): parcours Atlas Meeting`
- [ ] **Step 5: Ouvrir à une agence pilote** depuis sa fiche `/plateforme`, une fois décidés D-MTG-06 (conservation, puis `LogRetention.JOURNALS`) et D-MTG-07 (palier). Accord explicite d'Adel requis.

**Écarts décidés au lot 6 :** une répétition se choisit à la création seulement ; on ne modifie ni n'annule une série entière. Un invité qui n'a pas répondu reçoit l'événement dans son agenda relié. Les réunions partent sur 93 jours, pour couvrir les 3 mois ; les rendez-vous restent à 90. Les réglages du faux LiveKit sont dans `application-e2e-h2-mock.yml`, le workflow de CI ne change pas. Le faux serveur ne transporte ni son ni image : dans le parcours 42, la fin de la réunion passe par l'API, et la salle réelle reste essayée à part avec LiveKit.

## Couverture

| Exigences | Tâche |
|---|---|
| EX-MTG-001, 002, 003, 005, 050 (API) | 1 |
| EX-MTG-010 à 013, 023, 037 (sans visio), 051 | 2 |
| EX-MTG-004, 014, 015 | 3 |
| EX-MTG-016, 017, 024, 050 (menu), 052 | 4 |
| EX-MTG-020, 021, 034, 036, 037, 041 | 5, 6 |
| EX-MTG-022, 030 à 033, 035, 036, 038, 053 | 7 |
| EX-MTG-033 (notes), 040, 042 à 044 | 8 |
| EX-MTG-018, 019 | 9 |
