# SF-16 Agenda Google et Outlook : les rendez-vous d'Atlas dans l'agenda de chaque membre, avec Meet ou Teams

> **Type** : AS-IS  
> **Statut** : Livré (11/11), le 2026-12-29 (lot 3 du plan d'implémentation). Rien n'est essayé contre les vrais Google et Microsoft : leurs clients OAuth ne sont pas encore créés.  
> **Source de vérité** : Oui (synchronisation de l'agenda d'un membre)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-29, sur la branche `feat/sf16-agenda` (base `master` `fab73b1`)  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-15_socle_integrations.md` (connexion, jetons, états)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-01_portail_public.md` (réservation de visites en ligne)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-32_atlas_meeting.md` (réunions d'équipe et salle de visio d'Atlas)  
- `backend/.../calendar/` (`CalendarSyncService`, `GoogleCalendarProvider`, `MicrosoftCalendarProvider`)

## 1. En bref

Un agent qui planifie ses visites dans Atlas veut les voir dans l'agenda de son téléphone, et ne pas être réservé en ligne sur un créneau où il a déjà un rendez-vous personnel.

**Livré aujourd'hui** (`CalendarSyncService`) : un membre `ADMIN` ou `PRO` relie son agenda Google ou Outlook ; toutes les 10 minutes, ses rendez-vous Atlas des 90 prochains jours et ses réunions d'équipe non déclinées (SF-32) deviennent des événements de son agenda (créés, modifiés, retirés), et ses plages occupées des 30 prochains jours sont relevées pour que la réservation de visites en ligne ne les propose pas. Un flux iCal en lecture seule existe aussi.

**Livré le 2026-12-29** : tous les membres relient leur agenda (le `MANAGER` aussi) ; un rendez-vous « À distance » reçoit un lien Google Meet ou Microsoft Teams ; le client est invité quand l'agent le coche ; un déplacement ou une suppression faits dans l'agenda reviennent dans Atlas ; le membre choisit l'agenda où écrire ; à la déconnexion, ce qu'Atlas a ajouté reste, sauf « Les effacer aussi ». La connexion est celle du socle commun (SF-15).

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent, manager, administrateur | `PRO`, `MANAGER`, `ADMIN` | Relie son agenda, voit ses rendez-vous Atlas dans son agenda |
| Client (acquéreur, locataire, propriétaire) | aucun | Reçoit l'invitation et le lien de visioconférence quand l'agent l'invite |
| Visiteur du portail | aucun | Réserve une visite sur les créneaux libres |

## 3. Périmètre

**Inclus :** envoi des rendez-vous Atlas vers l'agenda du membre assigné ; lecture des plages occupées ; lien Meet ou Teams ; invitation du client ; retour vers Atlas d'un rendez-vous déplacé ou supprimé dans l'agenda ; choix de l'agenda cible quand le compte en a plusieurs.

**Exclu :** import dans Atlas des événements personnels (seules les plages occupées sont lues, sans titre ni invités) ; agenda partagé de l'agence (à rediscuter après la vague C) ; Zoom ; réunions d'équipe, qui ont leur salle dans Atlas (SF-32). Meet et Teams restent la visio des rendez-vous avec un client.

## 4. Exigences et parcours

| ID | Exigence | État |
|---|---|---|
| EX-AGD-001 | Un membre doit pouvoir relier son agenda Google ou Outlook depuis Paramètres → Intégrations. | Livré pour `ADMIN` et `PRO` (test `CalendarSyncBackendE2ETest`) |
| EX-AGD-002 | Les rendez-vous Atlas des 90 prochains jours dont le membre est l'assigné doivent apparaître dans son agenda, et suivre leurs modifications et annulations. | Livré (test `CalendarSyncBackendE2ETest`) |
| EX-AGD-003 | Les plages occupées des 30 prochains jours doivent être exclues des créneaux de visite proposés en ligne, sans enregistrer leur titre ni leurs invités. | Livré (test `CalendarSyncBackendE2ETest`) |
| EX-AGD-004 | Sans configuration OAuth de la plateforme, aucune connexion d'agenda ne doit être proposée. | Livré (test `CalendarNotConfiguredBackendE2ETest`) |
| EX-AGD-005 | Le `MANAGER` doit pouvoir relier son agenda comme les autres membres. | Livré : `PRO` couvre agents et managers (test `CalendarRoundTripBackendE2ETest.aManagerLinksHisCalendarLikeEveryMember`) |
| EX-AGD-006 | Un rendez-vous marqué « À distance » doit recevoir un lien Google Meet (compte Google) ou Microsoft Teams (compte Outlook professionnel), affiché sur la fiche du rendez-vous dans Atlas. | Livré : Meet par `conferenceData`, Teams par `isOnlineMeeting` ; un compte Outlook personnel refuse Teams, l'agent tape son lien (https) (tests `aRemoteAppointmentGetsAMeetLink_…`, `aWorkOutlookAddsTeams`, `aPersonalOutlookHasNoTeams_…`) |
| EX-AGD-007 | L'agent doit pouvoir cocher « Inviter le client » ; l'adresse e-mail du client est alors ajoutée aux invités et l'éditeur lui envoie l'invitation. Cette case est décochée par défaut. | Livré : invité sans les notes ni le lien du dossier ; sans e-mail, refusé (`AGENDA_CLIENT_EMAIL`) (tests `aRemoteAppointmentGetsAMeetLink_…`, `invitingNeedsTheClientsEmail_…`) |
| EX-AGD-008 | Un événement déplacé dans l'agenda doit déplacer le rendez-vous Atlas, si le nouveau créneau ne chevauche aucun autre rendez-vous Atlas du membre ; sinon le rendez-vous Atlas reste et l'agent est prévenu. | Livré : relu à chaque synchronisation (version de l'événement) ; les règles de l'agenda Atlas valent (heures, 3 mois, chevauchement du membre ou du client) (test `aMoveInTheCalendarMovesTheAppointment_unlessItOverlaps`) |
| EX-AGD-009 | Un événement supprimé dans l'agenda doit marquer le rendez-vous Atlas « À confirmer », sans l'annuler, et prévenir l'agent. | Livré : `appointment.calendar_removed_at`, « Le garder » le remet dans l'agenda (test `anEventDeletedInTheCalendarLeavesTheAppointmentToConfirm`) |
| EX-AGD-010 | Un membre dont le compte a plusieurs agendas doit pouvoir choisir celui où écrire ; par défaut, l'agenda principal. | Livré : `integration_connection.target_id` ; changer d'agenda y déplace les événements (test `theMemberChoosesTheCalendar_eventsMoveThere`) |
| EX-AGD-011 | La connexion d'agenda doit suivre les états et la déconnexion du socle (SF-15) ; à la déconnexion, Atlas retire de l'agenda les événements qu'il a créés si le membre choisit « Les effacer aussi ». | Livré : états du socle à l'écran ; `DELETE /api/v1/calendar?purge=true` (test `disconnectingKeepsAtlasEventsUnlessTheMemberErasesThem`) |

### UC-AGD1 — Un agent planifie une visite à distance

- **Déclencheur :** l'agent crée un rendez-vous et coche « À distance ».
- **Préconditions :** agenda Google ou Outlook relié.
- **Scénario nominal :** 1. Atlas crée l'événement avec un lien Meet ou Teams. 2. Le lien s'affiche sur le rendez-vous et dans la fiche du dossier. 3. Si « Inviter le client » est coché, le client reçoit l'invitation de l'éditeur. 4. Le message de rappel WhatsApp du rendez-vous (SF-09) contient le lien.
- **Variantes et erreurs :** compte Outlook personnel (outlook.com) : Teams n'est pas disponible ; Atlas affiche « Lien Teams indisponible pour un compte personnel. Ajoutez un lien vous-même. » et un champ libre. Client sans adresse e-mail : la case « Inviter le client » est grisée avec « Ajoutez l'e-mail du client pour l'inviter ».
- **Exigences :** EX-AGD-006, 007.

### UC-AGD2 — Un agent déplace un rendez-vous depuis son téléphone

- **Déclencheur :** l'agent déplace l'événement dans Google Agenda.
- **Scénario nominal :** à la synchronisation suivante (10 minutes au plus, ou par notification de l'éditeur quand elle existe), le rendez-vous Atlas prend le nouveau créneau ; l'historique du dossier l'indique.
- **Variantes et erreurs :** chevauchement avec un autre rendez-vous Atlas : rien ne change dans Atlas, l'agent voit « Le déplacement fait dans votre agenda chevauche une autre visite. Le rendez-vous Atlas garde son créneau. »
- **Exigences :** EX-AGD-008, 009.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-AGD-01 | Seuls les rendez-vous dont le membre est l'assigné, et les réunions d'équipe où il est invité et qu'il n'a pas déclinées, partent dans son agenda. | `CalendarSyncService` |
| R-AGD-02 | Des événements personnels, seules les plages occupées (début, fin) sont gardées ; un événement marqué « disponible » est ignoré. | `CalendarSyncService` (livré) |
| R-AGD-03 | Atlas ne modifie dans l'agenda que les événements qu'il a créés (`calendar_event_link`) : rendez-vous, et réunions d'équipe depuis V260 (SF-32). | `CalendarSyncService` (livré) |
| R-AGD-04 | Un client n'est invité que si l'agent le coche, pour chaque rendez-vous. | `CalendarSyncService.event`, `AppointmentService` (livré) |
| R-AGD-05 | En cas de conflit entre une modification dans Atlas et une dans l'agenda depuis la dernière synchronisation, Atlas garde la sienne et prévient l'agent. | `CalendarSyncService.pull` (livré) |

## 6. Modèle de données

Existant : `integration_connection` et `integration_oauth_state` (socle, SF-15 ; `calendar_connection` et `calendar_oauth_state` supprimées par V240), `calendar_event_link`, `calendar_busy_block`. Ajouté par `V261__Agenda_remote_and_calendar_return.sql` : `appointment.remote`, `appointment.meeting_url`, `appointment.meeting_link_unavailable` (pas de Teams sur le compte), `appointment.invite_client`, `appointment.calendar_removed_at` (« À confirmer ») ; `calendar_event_link.external_etag` (version de l'événement chez l'éditeur) ; `integration_connection.target_id` et `target_label` (agenda choisi).

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER | Visiteur |
|---|---|---|---|---|---|
| Relier son agenda | Oui | Oui | Oui | Non | Non |
| Inviter un client à un rendez-vous | Oui | Oui | Oui, sur ses rendez-vous | Non | Non |
| Réserver une visite sur un créneau libre | — | — | — | — | Oui |

## 8. API

`GET /api/v1/calendar` (avec `state`, `calendarName`, `onlineMeetings`), `POST /api/v1/calendar/connect/{provider}`, `POST /api/v1/calendar/sync`, `DELETE /api/v1/calendar?purge=`, `GET /api/v1/calendar/calendars`, `PUT /api/v1/calendar/target` `{calendarId}` (rôles `ADMIN`, `PRO`, ce dernier couvrant les managers) ; le retour OAuth est `GET /api/v1/portal/integrations/oauth/callback` (socle). Rendez-vous : champs `remote`, `meetingUrl`, `inviteClient` en écriture ; `meetingLinkUnavailable`, `clientEmailKnown`, `calendarRemovedAt` en lecture. Refus : `AGENDA_MEETING_URL` (lien autre que https), `AGENDA_CLIENT_EMAIL` (client sans e-mail).

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/agenda` | Google Agenda ou Outlook | Relier, voir l'état du socle, choisir l'agenda, déconnecter avec ou sans « Les effacer aussi » |
| Formulaire de rendez-vous (`components/appointment-form-dialog`) | Cases « À distance » et « Inviter le client », lien, « À confirmer » | Créer un rendez-vous à distance, rejoindre ou copier le lien, garder un rendez-vous supprimé de l'agenda |
| Dossier, onglet Rendez-vous | Lien de visioconférence, badge « À confirmer » | Rejoindre |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Invitation à un rendez-vous | Client | E-mail envoyé par Google ou Microsoft | Choix de l'agent pour ce rendez-vous (R-AGD-04) |
| Déplacement refusé ou suppression dans l'agenda | Agent | In-app | Non |

## 11. Conformité et sécurité

Les titres, lieux et invités des événements personnels ne sont pas enregistrés (R-AGD-02) ; un événement créé par Atlas est relu par son identifiant, avec ses heures et sa version seulement. L'adresse e-mail du client n'est envoyée à Google ou Microsoft que sur le choix de l'agent ; l'événement d'un client invité ne contient ni les notes de l'agent ni le lien du dossier. La politique de confidentialité doit le mentionner (à faire avec l'avocat). La liste des agendas du compte demande l'autorisation Google `calendar.calendarlist.readonly`, ajoutée à la demande de connexion. Le reste suit SF-15.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-AGD-001 | EX-AGD-002, 003 | Étant donné un agent relié à Google, quand la synchronisation tourne, alors son rendez-vous Atlas apparaît dans l'agenda et ses plages occupées sont relevées. | `CalendarSyncBackendE2ETest.googleConnectionPushesAppointmentsAndReadsBusyTimes` |
| CA-AGD-002 | EX-AGD-001, R-AGD-02 | Étant donné un agenda Outlook, quand un événement est marqué disponible, alors il n'est pas relevé ; un retour OAuth invalide ou d'un autre membre ne relie rien. | `CalendarSyncBackendE2ETest.outlookConnectionSkipsFreeEvents_andBadOrForeignCallbacksConnectNothing` |
| CA-AGD-003 | EX-AGD-004 | Sans client OAuth configuré, aucune connexion n'est proposée. | `CalendarNotConfiguredBackendE2ETest.nothingIsOfferedWithoutThePlatformsOAuthClient` |
| CA-AGD-004 | EX-AGD-005 | Étant donné un `MANAGER`, quand il demande la connexion Google, alors il reçoit l'adresse de consentement. | `CalendarRoundTripBackendE2ETest.aManagerLinksHisCalendarLikeEveryMember` |
| CA-AGD-005 | EX-AGD-006 | Étant donné un rendez-vous à distance d'un agent relié à Google, alors le rendez-vous porte un lien `meet.google.com`. | `CalendarRoundTripBackendE2ETest.aRemoteAppointmentGetsAMeetLink_andTheClientIsInvitedOnlyWhenTicked` |
| CA-AGD-006 | EX-AGD-007 | Étant donné « Inviter le client » décoché, alors l'événement créé n'a aucun invité. | `CalendarRoundTripBackendE2ETest.aRemoteAppointmentGetsAMeetLink_andTheClientIsInvitedOnlyWhenTicked` |
| CA-AGD-007 | EX-AGD-008 | Étant donné un événement déplacé sur un créneau libre, quand la synchronisation tourne, alors le rendez-vous Atlas a le nouveau créneau et l'historique du dossier l'indique. | `CalendarRoundTripBackendE2ETest.aMoveInTheCalendarMovesTheAppointment_unlessItOverlaps` |
| CA-AGD-008 | EX-AGD-009 | Étant donné un événement supprimé dans l'agenda, alors le rendez-vous Atlas n'est pas annulé et passe « À confirmer ». | `CalendarRoundTripBackendE2ETest.anEventDeletedInTheCalendarLeavesTheAppointmentToConfirm` |

## 13. Indicateurs

Part des agents actifs avec un agenda relié ; part des rendez-vous à distance ; nombre de déplacements faits depuis l'agenda.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-AGD-01 | Agenda complété avec Meet ou Teams, tous les rôles, en vague A | Décidé (plan des intégrations) | 2026-12-15 | Adel |
| D-AGD-02 | Une suppression dans l'agenda annule-t-elle le rendez-vous Atlas ? | Proposition : non, il passe « À confirmer » (EX-AGD-009). Codé ainsi le 2026-12-29 | — | À décider |
| D-AGD-03 | Zoom en plus de Meet et Teams ? | Proposition : non au lancement ; un lien Zoom se tape à la main | — | À décider |
| D-AGD-04 | Un déplacement fait dans l'agenda suit-il les règles de l'agenda Atlas (lundi-samedi 9 h-19 h, 3 mois, client libre) en plus du chevauchement ? | Proposition : oui, comme à l'écran ; refusé, l'agent est prévenu et l'événement reprend le créneau Atlas. Codé ainsi | — | À décider |
| D-AGD-05 | En reliant un autre agenda, ce qu'Atlas a ajouté dans l'ancien est-il effacé ? | Proposition : oui (sinon les rendez-vous seraient en double) ; à la déconnexion, gardé sauf « Les effacer aussi ». Codé ainsi | — | À décider |
