# SF-16 Agenda Google et Outlook : les rendez-vous d'Atlas dans l'agenda de chaque membre, avec Meet ou Teams

> **Type** : AS-IS (connexion, envoi des rendez-vous, plages occupées) + TO-BE (tous les rôles, visioconférence, retour des modifications)  
> **Statut** : Brouillon. Le cœur est livré ; les compléments sont prévus en vague A (janvier 2027), décision du 2026-12-15.  
> **Source de vérité** : Oui (synchronisation de l'agenda d'un membre)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-15, sur `master` au commit `cfae93f`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-15_socle_integrations.md` (connexion, jetons, états)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-01_portail_public.md` (réservation de visites en ligne)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-32_atlas_meeting.md` (réunions d'équipe et salle de visio d'Atlas)  
- `backend/.../calendar/` (`CalendarSyncService`, `GoogleCalendarProvider`, `MicrosoftCalendarProvider`)

## 1. En bref

Un agent qui planifie ses visites dans Atlas veut les voir dans l'agenda de son téléphone, et ne pas être réservé en ligne sur un créneau où il a déjà un rendez-vous personnel.

**Livré aujourd'hui** (`CalendarSyncService`) : un membre `ADMIN` ou `PRO` relie son agenda Google ou Outlook ; toutes les 10 minutes, ses rendez-vous Atlas des 90 prochains jours et ses réunions d'équipe non déclinées (SF-32) deviennent des événements de son agenda (créés, modifiés, retirés), et ses plages occupées des 30 prochains jours sont relevées pour que la réservation de visites en ligne ne les propose pas. Un flux iCal en lecture seule existe aussi.

**À faire en vague A** : ouvrir l'agenda à tous les rôles (le `MANAGER` n'y a pas accès), ajouter un lien Google Meet ou Microsoft Teams aux rendez-vous à distance, inviter le client quand l'agent le choisit, et faire revenir dans Atlas un déplacement ou une suppression faits depuis l'agenda. La connexion passe sur le socle commun (SF-15).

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
| EX-AGD-005 | Le `MANAGER` doit pouvoir relier son agenda comme les autres membres. | À faire |
| EX-AGD-006 | Un rendez-vous marqué « À distance » doit recevoir un lien Google Meet (compte Google) ou Microsoft Teams (compte Outlook professionnel), affiché sur la fiche du rendez-vous dans Atlas. | À faire |
| EX-AGD-007 | L'agent doit pouvoir cocher « Inviter le client » ; l'adresse e-mail du client est alors ajoutée aux invités et l'éditeur lui envoie l'invitation. Cette case est décochée par défaut. | À faire |
| EX-AGD-008 | Un événement déplacé dans l'agenda doit déplacer le rendez-vous Atlas, si le nouveau créneau ne chevauche aucun autre rendez-vous Atlas du membre ; sinon le rendez-vous Atlas reste et l'agent est prévenu. | À faire |
| EX-AGD-009 | Un événement supprimé dans l'agenda doit marquer le rendez-vous Atlas « À confirmer », sans l'annuler, et prévenir l'agent. | À faire |
| EX-AGD-010 | Un membre dont le compte a plusieurs agendas doit pouvoir choisir celui où écrire ; par défaut, l'agenda principal. | À faire |
| EX-AGD-011 | La connexion d'agenda doit suivre les états et la déconnexion du socle (SF-15) ; à la déconnexion, Atlas retire de l'agenda les événements qu'il a créés si le membre choisit « Les effacer aussi ». | À faire |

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
| R-AGD-03 | Atlas ne modifie dans l'agenda que les événements qu'il a créés (`calendar_event_link`) : rendez-vous, et réunions d'équipe depuis V258 (SF-32). | `CalendarSyncService` (livré) |
| R-AGD-04 | Un client n'est invité que si l'agent le coche, pour chaque rendez-vous. | À créer |
| R-AGD-05 | En cas de conflit entre une modification dans Atlas et une dans l'agenda depuis la dernière synchronisation, Atlas garde la sienne et prévient l'agent. | À créer |

## 6. Modèle de données

Existant : `integration_connection` et `integration_oauth_state` (socle, SF-15 ; `calendar_connection` et `calendar_oauth_state` supprimées par V240), `calendar_event_link`, `calendar_busy_block`. À ajouter : `appointment.remote` (booléen), `appointment.meeting_url`, `appointment.invite_client` ; `calendar_event_link.external_etag` pour repérer une modification faite dans l'agenda ; choix de l'agenda cible sur la connexion.

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER | Visiteur |
|---|---|---|---|---|---|
| Relier son agenda | Oui | Oui (à faire) | Oui | Non | Non |
| Inviter un client à un rendez-vous | Oui | Oui | Oui, sur ses rendez-vous | Non | Non |
| Réserver une visite sur un créneau libre | — | — | — | — | Oui |

## 8. API

Existant : `GET /api/v1/calendar`, `POST /api/v1/calendar/connect/{provider}`, `POST /api/v1/calendar/sync`, `DELETE /api/v1/calendar`, `GET /api/v1/portal/calendar/oauth/callback` (rôles `ADMIN`, `PRO`) ; depuis le lot 1.4 de SF-15, ces routes délèguent au socle et le retour OAuth est `GET /api/v1/portal/integrations/oauth/callback`. Cible : les routes du socle (SF-15) ; champs `remote`, `inviteClient`, `meetingUrl` sur les rendez-vous.

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/integrations` | Cartes Google Agenda et Outlook | Relier, choisir l'agenda, voir la dernière synchronisation |
| Formulaire de rendez-vous (existant) | Cases « À distance » et « Inviter le client » | Créer un rendez-vous à distance |
| Fiche du rendez-vous | Lien de visioconférence | Rejoindre ou copier le lien |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Invitation à un rendez-vous | Client | E-mail envoyé par Google ou Microsoft | Choix de l'agent pour ce rendez-vous (R-AGD-04) |
| Déplacement refusé ou suppression dans l'agenda | Agent | In-app | Non |

## 11. Conformité et sécurité

Les titres, lieux et invités des événements personnels ne sont pas enregistrés (R-AGD-02). L'adresse e-mail du client n'est envoyée à Google ou Microsoft que sur le choix de l'agent ; la politique de confidentialité doit le mentionner. Le reste suit SF-15.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-AGD-001 | EX-AGD-002, 003 | Étant donné un agent relié à Google, quand la synchronisation tourne, alors son rendez-vous Atlas apparaît dans l'agenda et ses plages occupées sont relevées. | `CalendarSyncBackendE2ETest.googleConnectionPushesAppointmentsAndReadsBusyTimes` |
| CA-AGD-002 | EX-AGD-001, R-AGD-02 | Étant donné un agenda Outlook, quand un événement est marqué disponible, alors il n'est pas relevé ; un retour OAuth invalide ou d'un autre membre ne relie rien. | `CalendarSyncBackendE2ETest.outlookConnectionSkipsFreeEvents_andBadOrForeignCallbacksConnectNothing` |
| CA-AGD-003 | EX-AGD-004 | Sans client OAuth configuré, aucune connexion n'est proposée. | `CalendarNotConfiguredBackendE2ETest.nothingIsOfferedWithoutThePlatformsOAuthClient` |
| CA-AGD-004 | EX-AGD-005 | Étant donné un `MANAGER`, quand il demande la connexion Google, alors il reçoit l'adresse de consentement. | Sans test |
| CA-AGD-005 | EX-AGD-006 | Étant donné un rendez-vous à distance d'un agent relié à Google, alors le rendez-vous porte un lien `meet.google.com`. | Sans test |
| CA-AGD-006 | EX-AGD-007 | Étant donné « Inviter le client » décoché, alors l'événement créé n'a aucun invité. | Sans test |
| CA-AGD-007 | EX-AGD-008 | Étant donné un événement déplacé sur un créneau libre, quand la synchronisation tourne, alors le rendez-vous Atlas a le nouveau créneau et l'historique du dossier l'indique. | Sans test |
| CA-AGD-008 | EX-AGD-009 | Étant donné un événement supprimé dans l'agenda, alors le rendez-vous Atlas n'est pas annulé et passe « À confirmer ». | Sans test |

## 13. Indicateurs

Part des agents actifs avec un agenda relié ; part des rendez-vous à distance ; nombre de déplacements faits depuis l'agenda.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-AGD-01 | Agenda complété avec Meet ou Teams, tous les rôles, en vague A | Décidé (plan des intégrations) | 2026-12-15 | Adel |
| D-AGD-02 | Une suppression dans l'agenda annule-t-elle le rendez-vous Atlas ? | Proposition : non, il passe « À confirmer » (EX-AGD-009) | — | À décider |
| D-AGD-03 | Zoom en plus de Meet et Teams ? | Proposition : non au lancement | — | À décider |
