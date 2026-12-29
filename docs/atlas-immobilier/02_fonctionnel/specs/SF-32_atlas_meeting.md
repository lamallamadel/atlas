# SF-32 Atlas Meeting : l'équipe planifie ses réunions, se voit en visio et garde les décisions, sans quitter Atlas

> **Type** : TO-BE  
> **Statut** : Brouillon. Maquette, composants visuels, lots 1 (API), 2 (écrans des réunions et des absences, agenda occupé), 3 (visio côté serveur) et 5 (compte rendu, actions vers Tâches) faits le 2026-12-28, lots 4 (entrée et salle) et 6 (réunion hebdomadaire, Google et Outlook, parcours) faits le 2026-12-29 ; le serveur de visio reste à commander.  
> **Source de vérité** : Oui (réunions d'équipe, absences des membres, salle de visio)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-29, commit `ea40efb`  
> **Dépendances** :  
- `docs/adr/0016-visio-livekit-hebergee.md` (serveur de visio)  
- `docs/atlas-immobilier/02_fonctionnel/02_regles_metier.md` § 4 (règles d'agenda R-RDV)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-16_agenda.md` (Google, Outlook, visio avec un client)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (modules)  
- `frontend/design-system-source/meeting.html` (maquette), stories Storybook « Pages/Atlas Meeting »  
- `docs/superpowers/plans/2026-12-28-atlas-meeting.md` (plan d'implémentation)

## 1. En bref

Une agence fait son point d'équipe hors d'Atlas : la réunion n'est dans aucun agenda Atlas, un visiteur peut réserver une visite en plein point du lundi, et ce qui est décidé se perd. Atlas Meeting met au même endroit la réunion, les absences, la visio, les décisions et les actions, qui deviennent des tâches.

| Lot | Contenu | État |
|---|---|---|
| 0 | Maquette, composants du design system | Fait le 2026-12-28 |
| 1 | Absences et réunions : données, API, droits, notifications | Fait le 2026-12-28 |
| 2 | Écrans liste, planification, absences ; agenda et créneaux occupés | Fait le 2026-12-28 |
| 3 | Serveur de visio, jetons, présences | Fait le 2026-12-28 et essayé avec un vrai LiveKit local ; machine à commander et essai de charge à faire |
| 4 | Entrée et salle | Fait le 2026-12-29 et essayé dans Chromium avec un vrai LiveKit local ; Safari, Firefox et téléphone à essayer |
| 5 | Compte rendu et actions vers Tâches | Fait le 2026-12-28 |
| 6 | Réunion hebdomadaire, envoi vers Google et Outlook, parcours de bout en bout | Fait le 2026-12-29 ; reste l'ouverture à une agence pilote, après D-MTG-06 et D-MTG-07 |

Les lots 1, 2 et 5 servent sans visio, pour une réunion au bureau.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Hôte | `ADMIN`, `MANAGER` ou `AGENT` | Crée la réunion ; la modifie, l'annule et la termine |
| Invité | `ADMIN`, `MANAGER` ou `AGENT` | Accepte ou décline, entre dans la salle, note décisions et actions |
| Direction | `ADMIN`, `MANAGER` | A les droits de l'hôte sur les réunions de l'agence, sauf un manager sur celles de l'administrateur : il lit celles où il est invité, « Occupé » pour les autres (D-MTG-09) ; déclare les absences de l'équipe et lit leurs motifs |
| Équipe Atlas | `SUPER_ADMIN` | Active le module pour une agence, voit si le serveur de visio est réglé |

Le comptable, le propriétaire particulier, le visiteur du portail et l'accès support n'ont aucun accès.

## 3. Périmètre

**Inclus :** réunions entre membres d'une même agence, planifiées ou immédiates ; absences ; ordre du jour ; salle de visio (micro, caméra, partage d'écran, main levée, discussion) ; présentation d'une annonce ou d'un dossier ; compte rendu ; tâches.

**Exclu :**
- clients, partenaires et visiteurs dans la salle : version suivante (D-MTG-05) ; une visio avec un client passe par Meet ou Teams (SF-16) ;
- enregistrement, transcription et résumé par l'IA (D-MTG-04) ;
- appel par téléphone, application mobile native, sous-salles, tableau blanc, fond flouté ;
- validation d'un congé et décompte de jours : Atlas note une absence, il ne gère pas les congés.

## 4. Exigences et parcours

### UC-MTG1 — Déclarer une absence

- **Déclencheur :** « Déclarer une absence », onglet Absences.
- **Scénario nominal :** 1. Le membre choisit les dates et un motif (Congé, Formation, Autre) ; la direction choisit aussi la personne. 2. Atlas enregistre et montre les réunions et rendez-vous déjà prévus sur ces jours. 3. Ces jours sortent des créneaux de visite en ligne.
- **Variantes et erreurs :** dates déjà couvertes : « Une absence est déjà déclarée sur ces jours. » Fin avant début : « La fin doit suivre le début. » Liste vide : « Aucune absence déclarée ».

| ID | Exigence | Lot |
|---|---|---|
| EX-MTG-001 | Un membre doit pouvoir déclarer et retirer ses absences, en jours entiers ; la direction, celles des membres dont elle gère l'agenda. | 1 |
| EX-MTG-002 | Le motif ne doit être lu que par l'intéressé et par qui gère son agenda ; les autres lisent « Absent ». L'écran le dit. | 1 |
| EX-MTG-003 | Aucun motif de santé ne doit être proposé, et aucun champ libre ne doit exister. | 1 |
| EX-MTG-004 | Pendant une absence, Atlas ne doit proposer aucune visite en ligne ni accepter un nouveau rendez-vous pour ce membre. | 2 |
| EX-MTG-005 | Une absence déclarée sur des jours déjà occupés doit être acceptée, avec la liste des rendez-vous à déplacer et des réunions concernées. Atlas n'annule rien seul. | 1 |

### UC-MTG2 — Planifier une réunion

- **Déclencheur :** « Planifier », ou « Réunion instantanée » pour commencer tout de suite avec toute l'équipe.
- **Scénario nominal :** 1. L'hôte saisit titre, date, heure, durée, participants, ordre du jour (un point par ligne) et, s'il veut, une annonce ou un dossier. 2. Atlas signale à côté de leur nom les collègues absents ou occupés. 3. Les invités reçoivent une notification et leur agenda se remplit. 4. Chacun peut décliner.
- **Variantes et erreurs :** titre vide : « Donnez un titre à la réunion. » Moment passé : « Choisissez une date et une heure à venir. » Aucun invité : « Invitez au moins un collègue. » Collègue pris : « Vous pouvez inviter un collègue occupé ou absent : il sera prévenu et pourra décliner. » Liste vide, chargement, erreur avec « Réessayer ». Agence en lecture seule : boutons d'écriture désactivés avec la raison.

| ID | Exigence | Lot |
|---|---|---|
| EX-MTG-010 | Tout membre doit pouvoir créer une réunion avec des membres actifs de son agence ; il en est l'hôte et le premier participant. | 1 |
| EX-MTG-011 | Un collègue absent ou occupé doit être signalé avant l'envoi, sans dire pourquoi à qui n'a pas le droit de le lire, et sans bloquer. | 1 |
| EX-MTG-012 | L'hôte et la direction doivent pouvoir modifier et annuler une réunion prévue ; les participants sont prévenus. Un nouvel horaire remet leurs réponses « en attente », sauf pour une réunion commencée dont seule la fin change. | 1 |
| EX-MTG-013 | Un invité doit pouvoir décliner puis accepter de nouveau, tant que la réunion n'est ni terminée ni annulée. L'hôte apprend les deux. Accepter alors que son créneau est déjà pris demande une confirmation. | 1 |
| EX-MTG-014 | La réunion doit occuper le créneau de chaque participant qui n'a pas décliné : ni visite en ligne, ni nouveau rendez-vous. Décliner ou annuler le libère. | 2 |
| EX-MTG-015 | Un membre non invité doit lire seulement « Occupé » dans l'agenda d'un collègue ; un participant y lit le titre et ouvre la réunion. | 2 |
| EX-MTG-016 | L'onglet « À venir » doit montrer d'abord la réunion en cours, puis les suivantes par date ; « Passées », les plus récentes d'abord. | 2 |
| EX-MTG-017 | « Réunion instantanée » doit créer la réunion, prévenir l'équipe active et mener à l'entrée de la salle. | 4 |
| EX-MTG-018 | Une réunion doit pouvoir se répéter chaque semaine, 12 fois au plus et dans la limite de 3 mois ; chaque occurrence se modifie et s'annule seule. Chaque invité est prévenu une seule fois pour la série ; une seule date refusée, et rien n'est créé. Les disponibilités portent sur toutes les semaines : un collègue pris une seule fois est signalé, avec la date. | 6 |
| EX-MTG-019 | Une réunion doit partir dans l'agenda Google ou Outlook relié de chaque participant, et en sortir s'il décline ou si elle est annulée. L'événement porte le titre et le lien vers Atlas, ni ordre du jour ni invités ; il suit dans les 10 minutes. L'abonnement iCal ne contient pas les réunions. | 6 |

### UC-MTG3 — Entrer dans la salle

- **Déclencheur :** « Rejoindre », ou « Rejoindre avec un code » puis le code lu à voix haute par un collègue.
- **Préconditions :** être invité ; salle ouverte (10 minutes avant le début) ; serveur de visio réglé.
- **Scénario nominal :** 1. L'écran d'entrée montre l'aperçu de la caméra, l'ordre du jour et les participants. 2. Le membre règle micro et caméra. 3. « Entrer dans la réunion ».
- **Variantes et erreurs :** trop tôt : « La salle ouvre 10 minutes avant le début. » Micro et caméra refusés : « Autorisez-les dans la barre d'adresse du navigateur, ou entrez sans eux. » Visio en panne : « La visio est indisponible pour le moment. Réessayez dans quelques minutes. » Réunion annulée : dit pourquoi l'entrée n'est plus là. Code faux ou réunion d'une autre agence : « Code inconnu. Vérifiez-le auprès de l'hôte. »

| ID | Exigence | Lot |
|---|---|---|
| EX-MTG-020 | Seul un participant invité doit obtenir l'accès à la salle ; Atlas délivre un accès personnel, valable pour cette salle seulement. | 3 |
| EX-MTG-021 | La salle doit ouvrir 10 minutes avant le début et l'accès être refusé avant, après la fin et après une annulation. | 3 |
| EX-MTG-022 | Aucune caméra ni aucun micro ne doit s'ouvrir avant l'écran d'entrée ; on doit pouvoir entrer sans eux. | 4 |
| EX-MTG-023 | Un code doit mener un participant connecté à l'entrée de la réunion. Il n'ouvre rien à qui n'est pas invité, et 10 codes faux en une heure bloquent l'essai jusqu'à l'heure suivante. | 4 |
| EX-MTG-024 | Sans serveur de visio, réunions, absences et comptes rendus doivent marcher, et la salle n'est pas proposée. | 2 |

### UC-MTG4 — Tenir la réunion

- **Scénario nominal :** 1. Les vignettes montrent les présents ; celui qui parle a un cadre et une icône. 2. L'hôte coche les points traités. 3. Quelqu'un présente l'annonce liée ou partage son écran. 4. Les participants notent décisions et actions dans le panneau « Suivi ». 5. Chacun quitte ; l'hôte peut terminer pour tous.
- **Variantes et erreurs :** connexion perdue : « Connexion perdue. Nous essayons de vous reconnecter… » Seul : « Vous êtes seul pour l'instant. Les invités ont été prévenus. » Élément interdit : « Élément hors de vos droits ». Avant un partage d'écran : « Vos collègues verront tout ce que vous partagez, même ce qu'ils n'ont pas le droit d'ouvrir dans Atlas. »

| ID | Exigence | Lot |
|---|---|---|
| EX-MTG-030 | Chacun doit pouvoir couper et rétablir micro et caméra, lever et baisser la main, au clavier comme à la souris. | 4 |
| EX-MTG-031 | Le partage d'écran doit être proposé sur ordinateur, après l'avertissement ; un seul partage ou une seule présentation à la fois. | 4 |
| EX-MTG-032 | « Présenter à l'équipe » doit envoyer la référence de l'annonce ou du dossier, jamais son contenu ; chacun l'ouvre avec ses droits. | 4 |
| EX-MTG-033 | Pendant la réunion, tout participant présent doit pouvoir cocher un point, noter une décision et une action ; les autres le voient sans recharger. | 4 |
| EX-MTG-034 | L'hôte et la direction doivent pouvoir couper le micro d'un participant ; lui seul peut le rouvrir. | 4 |
| EX-MTG-035 | La discussion doit rester dans la salle : jamais envoyée au serveur d'Atlas ni conservée, et l'écran le dit. | 4 |
| EX-MTG-036 | « Quitter » ne doit faire sortir que soi ; « Terminer pour tous », réservé à l'hôte et à la direction, demande confirmation. | 4 |
| EX-MTG-037 | Une réunion doit se terminer seule quand la salle est vide depuis 10 minutes, ou à l'heure prévue si personne n'y est entré. | 1, 3 |
| EX-MTG-038 | Après une coupure, la salle doit se reconnecter seule et le dire. | 4 |

### UC-MTG5 — Lire et finir le compte rendu

- **Déclencheur :** fin de la réunion, ou « Compte rendu » dans « Passées ».
- **Scénario nominal :** 1. L'écran montre décisions, actions, ordre du jour et présences. 2. L'hôte complète. 3. « Ajouter aux tâches » crée une tâche par action, pour son responsable et à son échéance.
- **Variantes et erreurs :** rien noté : « Aucune décision notée. », « Aucune action notée. » Tout est déjà ajouté : « Toutes les actions sont déjà dans les tâches. » Réunion sans visio : « Présences non relevées ».

| ID | Exigence | Lot |
|---|---|---|
| EX-MTG-040 | Le compte rendu doit montrer les points traités et non traités, les décisions, les actions et les présences. | 5 |
| EX-MTG-041 | Un présent doit être quelqu'un qui est entré dans la salle ; un excusé, un invité absent qui avait décliné ou déclaré une absence ; les autres sont absents. Sans visio, Atlas ne déduit rien. | 3 |
| EX-MTG-042 | Après la réunion, seuls l'hôte et la direction doivent pouvoir compléter ou corriger les notes. | 5 |
| EX-MTG-043 | Chaque action doit créer une tâche une seule fois, même après un double clic ; une action ajoutée ensuite n'ajoute que la sienne. | 5 |
| EX-MTG-044 | Une action devenue tâche doit le montrer, et ne plus se modifier depuis le compte rendu. | 5 |

### Exigences communes

| ID | Exigence | Lot |
|---|---|---|
| EX-MTG-050 | Le module `module.meeting` doit être coupé par défaut ; coupé, ni menu, ni écran, ni API, et réunions et absences déjà saisies ne prennent plus de créneau. | 1 |
| EX-MTG-051 | Aucune donnée ne doit être lisible depuis une autre agence, ni par un comptable, un propriétaire ou un accès support. | 1 |
| EX-MTG-052 | Chaque écran doit respecter le design system et WCAG 2.1 AA, en clair et en sombre, de 390 à 1 280 px. | 2, 4, 5 |
| EX-MTG-053 | La bibliothèque de visio ne doit se charger qu'en entrant dans une réunion. | 4 |

## 5. Règles métier

| ID | Règle | Où elle sera appliquée |
|---|---|---|
| R-MTG-01 | 2 à 30 participants, hôte compris, membres actifs de la même agence ; jamais le comptable. | `MeetingRules`, `MeetingService` |
| R-MTG-02 | 15 minutes à 4 heures, dans la même journée ; jamais dans le passé (tolérance de 5 minutes) ; 3 mois à l'avance au plus, au jour près. Aucune contrainte d'heure : c'est une réunion interne. | `MeetingRules` |
| R-MTG-03 | Inviter quelqu'un d'occupé avertit ; prendre un rendez-vous pendant une réunion acceptée ou en attente est refusé (`AGENDA_CONFLICT`). | `MeetingService`, `AgendaConflicts` |
| R-MTG-04 | Une absence couvre des jours entiers, 60 jours au plus, 12 mois à l'avance au plus ; deux absences d'une même personne ne se chevauchent pas. | `AbsenceService`, sous le verrou de l'agence |
| R-MTG-05 | Une absence passée ne se retire plus. | `AbsenceService` |
| R-MTG-06 | Pour une demi-journée, le membre utilise un créneau personnel (R-RDV-09), qui reste privé. | Écran Absences |
| R-MTG-07 | Le titre d'une réunion, l'ordre du jour et le compte rendu sont lus par les participants et par qui gère l'agenda de l'hôte seulement (un manager ne gère pas celui de l'administrateur). | `MeetingAccess` |
| R-MTG-08 | L'élément lié est gardé par sa sorte et son numéro. Son titre est relu à chaque affichage avec les droits du lecteur ; sinon « Élément hors de vos droits ». | `MeetingLinks` |
| R-MTG-09 | Une réunion terminée ou annulée ne change plus d'horaire, de participants ni de statut. | `MeetingService` |
| R-MTG-10 | Retirer un participant pendant la réunion le fait sortir de la salle. | `MeetingRoomService` |
| R-MTG-12 | Une action revient à un participant encore actif, à une échéance d'aujourd'hui ou plus tard ; si cette personne est partie depuis, rien n'est envoyé tant que l'action n'est pas retirée ; 100 décisions et 100 actions au plus par réunion. Sa tâche est due à 18 h et ne cite pas le titre de la réunion : la liste des tâches se lit par toute l'agence. | `MeetingNotesService` |
| R-MTG-11 | Le nom affiché dans la salle vient d'Atlas, jamais de ce que déclare le navigateur du participant. | `meeting-room.component` |

## 6. Modèle de données

Migration `V259__Atlas_meeting.sql` (ou le prochain numéro libre), puis `V260__Meeting_series_and_calendar.sql` au lot 6. Toutes les tables ont `org_id`, les colonnes de `BaseEntity`, `@Filter(orgIdFilter)`, des dates `TIMESTAMP WITH TIME ZONE` et des clés étrangères `(org_id, meeting_id)`.

| Table | Colonnes propres | Contraintes |
|---|---|---|
| `meeting` | `series_id` (première réunion de la série, V260), `title` (120), `start_time`, `end_time`, `status`, `host_id`, `join_code` (9), `room_key` (64), `linked_kind`, `linked_id`, `reminded_at`, `started_at`, `ended_at` | `status` dans `PLANNED, LIVE, ENDED, CANCELLED` ; `linked_kind` dans `ANNONCE, DOSSIER` ou nul, avec `linked_id` ; `end_time > start_time` ; `join_code` unique par agence ; `room_key` unique |
| `meeting_participant` | `meeting_id`, `user_id`, `reply`, `joined_at`, `left_at`, `attendance` | `reply` dans `PENDING, ACCEPTED, DECLINED` ; `attendance` dans `PRESENT, EXCUSED, ABSENT` ou nul ; unique `(meeting_id, user_id)` |
| `meeting_agenda_item` | `meeting_id`, `position`, `title` (200), `done` | — |
| `meeting_decision` | `meeting_id`, `text` (500) | — |
| `meeting_action` | `meeting_id`, `title` (200), `assignee_id`, `due_date`, `sent_at`, `task_id` | `task_id` unique, clé étrangère vers `task`, vidée si la tâche est supprimée ; `sent_at` dit que l'action est devenue une tâche |
| `member_absence` | `user_id`, `start_date`, `end_date`, `reason` | `reason` dans `LEAVE, TRAINING, OTHER` ; `end_date >= start_date` |
| `calendar_event_link` (existante, V260) | `meeting_id` ; `appointment_id` devient facultatif | un rendez-vous ou une réunion, jamais les deux ; unique `(integration_connection_id, meeting_id)` |

`linked_id` n'est volontairement pas une colonne `dossier_id` : une réunion ne doit pas disparaître pour ses participants quand son dossier est archivé ou hors de leur portée. L'accès au dossier est vérifié à la lecture (R-MTG-08).

**Cycle de vie :** `PLANNED` → `LIVE` (première entrée) → `ENDED` (terminée pour tous, salle vide 10 minutes) ; `PLANNED` → `ENDED` (heure de fin passée, personne n'est entré ; ou terminée par l'hôte ou la direction une fois l'heure de début passée) ; `PLANNED` → `CANCELLED`. Une salle vidée avant l'heure, ou dans les 10 premières minutes, ne finit pas la réunion : d'autres peuvent encore venir. Si le serveur de visio ne répond plus, une réunion en cours finit une heure après l'heure prévue ; s'il a été retiré des réglages, elle finit à l'heure prévue. Reporter une réunion vide sa salle. `attendance` est rempli au passage à `ENDED`, seulement si quelqu'un est entré : une absence retirée ensuite ne change pas le compte rendu.

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT | ACCOUNTANT | OWNER, visiteur |
|---|---|---|---|---|---|
| Créer une réunion | Oui | Oui | Oui | Non | Non |
| Lire une réunion et son compte rendu | Toutes | Celles des agents et des managers, et celles où il est invité | Les siennes | Non | Non |
| Modifier, annuler, terminer, compléter le compte rendu | Toutes | Celles des agents et des managers | Celles dont il est l'hôte | Non | Non |
| Entrer dans la salle | S'il est invité | S'il est invité | S'il est invité | Non | Non |
| Déclarer une absence | Pour tous | Pour soi, les agents et les managers | Pour soi | Non | Non |
| Lire un motif d'absence | Tous | Le sien, agents et managers | Le sien | Non | Non |

La gestion des absences suit `AgendaAccess.canManage`. L'équipe Atlas n'entre jamais dans une salle, même avec un accès support ouvert.

## 8. API

Toutes les routes sont sous `@RequiresFeature(MODULE_MEETING)` et `hasAnyRole('ADMIN', 'PRO')`. Une réunion illisible répond 404 `MEETING_NOT_FOUND`.

| Méthode | Route | Qui | Réponses |
|---|---|---|---|
| GET | `/api/v1/absences?from&to` | Membre | 200 ; `reason` absent quand il n'est pas lisible |
| POST | `/api/v1/absences` | Membre, direction | 201 `{absence, appointments, meetings}` ; 400 `ABSENCE_DATES`, `ABSENCE_REASON` ; 403 `AGENDA_NOT_YOURS` ; 409 `ABSENCE_OVERLAP` |
| DELETE | `/api/v1/absences/{id}` | Membre, direction | 204 ; 403 ; 404 ; 409 `ABSENCE_PAST` |
| GET | `/api/v1/meetings?view=UPCOMING\|PAST&page&size` | Membre | 200, page de 50 au plus ; `videoReady` |
| GET | `/api/v1/meetings/{id}` | Participant, direction | 200, avec les droits du lecteur (`canEdit`, `canEnter`, `canNote`) ; 404 |
| GET | `/api/v1/meetings/availability?start&end&except&weeks` | Membre | 200 `[{userId, state, later}]`, `state` = `FREE`, `BUSY` ou `ABSENT` ; `later` (`[{date, state}]`) : semaines suivantes où il est pris, absent s'il n'y en a pas ; 400 `MEETING_WEEKS` |
| POST | `/api/v1/meetings` | Membre | 201 ; 400 `MEETING_TITLE`, `MEETING_PAST`, `MEETING_TOO_FAR`, `MEETING_DURATION`, `MEETING_PARTICIPANTS`, `MEETING_AGENDA` (50 points au plus, 200 caractères), `MEETING_LINK`, `MEETING_WEEKS` (`weeks`, 2 à 12, absent = une seule fois ; ignoré en modification) |
| POST | `/api/v1/meetings/instant` | Membre | 201, réunion de 30 minutes ouverte tout de suite ; 400 `MEETING_TEAM_TOO_LARGE` au-delà de 30 membres actifs |
| PUT | `/api/v1/meetings/{id}` | Hôte, direction | 200 ; mêmes 400 ; 403 `MEETING_NOT_HOST` ; 409 `MEETING_CLOSED`, `MEETING_STARTED` (en cours, le début ne change plus) |
| POST | `/api/v1/meetings/{id}/cancel` | Hôte, direction | 200 ; 403 ; 409 `MEETING_CLOSED`, `MEETING_STARTED` (en cours, on la termine) |
| PUT | `/api/v1/meetings/{id}/reply` | Invité | 200 ; 400 `MEETING_REPLY` (hôte, réponse inconnue) ; 403 `MEETING_NOT_INVITED` ; 409 `MEETING_CLOSED` ; 409 `MEETING_SLOT_TAKEN`, à répéter avec `confirmTaken: true` |
| POST | `/api/v1/meetings/join` `{code}` | Membre | 200 `{id}` ; 404 `MEETING_CODE_UNKNOWN` ; 429 `MEETING_CODE_TRIES` |
| POST | `/api/v1/meetings/{id}/room` | Invité | 200 `{url, token, participants}` (`participants` = `[{id, name}]`, dans la salle `p<id>`) ; 402 en lecture seule ; 403 `MEETING_NOT_INVITED` ; 409 `MEETING_ROOM_CLOSED` ; 503 `VIDEO_UNAVAILABLE` |
| POST | `/api/v1/meetings/{id}/end` | Hôte, direction | 200 ; 403 ; 409 `MEETING_CLOSED`, `MEETING_NOT_STARTED` |
| POST | `/api/v1/meetings/{id}/participants/{participantId}/mute` | Hôte, direction | 204, même si la personne n'est pas dans la salle ; 403 ; 404 `MEETING_PARTICIPANT` ; 503 |
| PUT | `/api/v1/meetings/{id}/agenda/{itemId}` `{done}` | Qui peut noter | 200 ; 403 ; 409 |
| POST, DELETE | `/api/v1/meetings/{id}/decisions[/{decisionId}]` | Qui peut noter | 201, 204 ; 400 `MEETING_NOTE` ; 403 |
| POST, DELETE | `/api/v1/meetings/{id}/actions[/{actionId}]` | Qui peut noter | 201, 204 ; 400 ; 403 ; 409 `MEETING_ACTION_SENT` |
| POST | `/api/v1/meetings/{id}/actions/tasks` | Hôte, direction | 200 `{created}` ; 403 ; 409 `MEETING_CLOSED`, `MEETING_ACTION_ASSIGNEE` |
| POST | `/api/v1/webhooks/livekit` | Serveur de visio, signature obligatoire | 200 ; 401 ; 503 sans clé |

« Qui peut noter » : un participant présent tant que la réunion est `LIVE` ; l'hôte et la direction tant qu'elle n'est pas annulée.

`GET /api/v1/agenda` gagne deux sortes de lignes, `MEETING` (`meetingId`, `title`) et `ABSENCE` ; pour qui n'a pas le droit de lire, une réunion reste `BUSY`.

## 9. Écrans

Entrée « Atlas Meeting » du menu Activité, sous Agenda. Chaque écran a sa maquette et sa story.

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/reunions?onglet=a-venir` | Réunions à venir | Planifier, rejoindre, entrer un code, lancer une réunion instantanée |
| `/pro/reunions?onglet=passees` | Réunions passées | Ouvrir un compte rendu |
| `/pro/reunions?onglet=absences` | Absences | Déclarer, retirer |
| `/pro/reunions/:id` | Entrée | Régler micro et caméra, lire l'ordre du jour, décliner, modifier, annuler |
| `/pro/reunions/:id/salle` | Salle, plein écran, toujours sombre | Tenir la réunion |
| `/pro/reunions/:id/compte-rendu` | Compte rendu | Compléter, ajouter aux tâches |
| `/pro/calendar` | Agenda existant | Voir ses réunions et les absences |

Dans la salle, sous 1 024 px, le panneau prend la place des vignettes. Un rechargement de la salle ramène à l'entrée : la caméra ne s'ouvre jamais seule.

Composants du design system : `ds-call-stage`, `ds-participant-tile`, `ds-call-control`, plus `ds-page-header`, `ds-tabs`, `ds-dialog`, `ds-badge`, `ds-avatar`, `ds-empty-state`.

## 10. Notifications

Dans l'application seulement. L'auteur d'une action n'est jamais prévenu de sa propre action.

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Invitation, changement d'horaire, annulation, retrait | Participants concernés | In-app | Non (membre de l'agence) |
| Réunion instantanée | Participants | In-app | Non |
| La salle ouvre (10 minutes avant) | Participants qui n'ont pas décliné | In-app | Non |
| Invitation déclinée, ou acceptée après avoir été déclinée | Hôte | In-app | Non |
| Absence déclarée par la direction | Intéressé | In-app | Non |

## 11. Conformité et sécurité

- **Données :** nom et réponse des participants, heures d'entrée et de sortie, notes, absences. Ce sont des données de salariés : l'agence en est responsable et doit en informer son équipe ; la déclaration CNDP (loi 09-08) est à compléter avant l'ouverture, hébergement en France compris. À faire valider par le juriste.
- **Présences :** elles servent au compte rendu. Aucun cumul par personne, aucun rapport d'assiduité.
- **Son et image :** ils passent par le serveur de visio, chiffrés entre le navigateur et ce serveur, et n'y sont pas enregistrés. Ce n'est pas un chiffrement de bout en bout, et l'écran ne doit pas le prétendre.
- **Accès à la salle :** jeton signé par le backend, valable 5 minutes pour se connecter, limité à une salle, à un nom choisi au hasard par réunion. Il ne porte ni e-mail ni identifiant Keycloak : seulement le numéro du participant dans la réunion.
- **Agence :** le webhook retrouve l'agence par la salle, jamais par le contenu du message.
- **Notes :** texte simple, affiché sans HTML. Le compte rendu n'est ni envoyé à l'IA, ni ouvert à l'API publique, à MCP ou aux exports. Une action ajoutée aux tâches devient une tâche comme une autre, lue comme telle.
- **Conservation :** durée à décider (D-MTG-06) ; en attendant, rien n'est effacé.

## 12. Critères d'acceptation

Tests à écrire avec chaque lot. `Absence`, `Meeting`, `MeetingAgenda`, `MeetingRoom`, `MeetingReport` et `MeetingSeries` désignent `<nom>BackendE2ETest` ; « Parcours 42 » est `e2e/parcours/42-atlas-meeting.spec.ts`.

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-MTG-001 | EX-MTG-001 | Étant donné un manager, quand il déclare l'absence d'un agent, alors elle est créée ; pour l'administrateur, 403. Un agent ne déclare que la sienne. | `Absence` |
| CA-MTG-002 | EX-MTG-002 | Étant donné un congé d'Omar, quand Salma (agente) lit les absences, alors `reason` manque ; Omar et la direction le lisent. | `Absence` |
| CA-MTG-003 | EX-MTG-003 | Étant donné le motif `SICK` ou un texte libre, alors 400 `ABSENCE_REASON`. | `Absence` |
| CA-MTG-004 | EX-MTG-004 | Étant donné un agent absent mardi, alors aucun créneau de visite n'est proposé ce jour et un rendez-vous pour lui répond 409 `AGENDA_CONFLICT`. | `MeetingAgenda` |
| CA-MTG-005 | EX-MTG-005 | Étant donné un rendez-vous et une réunion mardi, quand l'absence est déclarée, alors les deux sont rendus et restent inchangés. | `Absence` |
| CA-MTG-006 | EX-MTG-010 | Étant donné un invité d'une autre agence, désactivé ou comptable, alors 400 `MEETING_PARTICIPANTS` et rien n'est créé. | `Meeting` |
| CA-MTG-007 | EX-MTG-011 | Étant donné un collègue en rendez-vous et un autre absent, alors `availability` rend `BUSY` et `ABSENT`, sans autre détail, et la création passe. | `Meeting` |
| CA-MTG-008 | EX-MTG-012 | Étant donné une réunion acceptée, quand l'heure change, alors la réponse redevient `PENDING` et l'invité est prévenu une fois ; un simple changement d'ordre du jour ne change rien aux réponses. | `Meeting` |
| CA-MTG-009 | EX-MTG-013 | Étant donné une invitation déclinée, quand l'invité accepte avant le début, alors son créneau est repris ; après la fin, 409. | `Meeting` |
| CA-MTG-010 | EX-MTG-014 | Étant donné une réunion de 10 h à 11 h, alors un rendez-vous à 10 h 30 répond 409 pour un participant, et passe pour celui qui a décliné. | `MeetingAgenda` |
| CA-MTG-011 | EX-MTG-015 | Étant donné un agent non invité, alors l'agenda ne contient ni le titre ni l'identifiant de la réunion. | `MeetingAgenda` |
| CA-MTG-012 | EX-MTG-016 | Étant donné une réunion en cours et deux à venir, alors celle en cours est la première. | `Meeting`, `meetings.component.spec.ts` |
| CA-MTG-013 | EX-MTG-017 | Quand un membre lance une réunion instantanée, alors les membres actifs sont prévenus et l'écran d'entrée s'ouvre. | `Meeting`, Parcours 42 |
| CA-MTG-014 | EX-MTG-018 | Étant donné 12 semaines demandées, alors 12 réunions existent ; annuler la troisième laisse les autres. | `MeetingSeries` |
| CA-MTG-015 | EX-MTG-019 | Étant donné un participant relié à Google, alors l'événement apparaît, puis disparaît quand il décline. | `MeetingCalendarBackendE2ETest` |
| CA-MTG-016 | EX-MTG-020 | Étant donné un membre non invité, même administrateur, alors 403 ; le jeton d'un invité n'ouvre que sa salle et expire après 5 minutes. | `MeetingRoom`, `LiveKitTokensTest` |
| CA-MTG-017 | EX-MTG-021 | 11 minutes avant : 409 ; 10 minutes avant : 200 ; après la fin ou l'annulation : 409. | `MeetingRoom` |
| CA-MTG-018 | EX-MTG-022 | Étant donné la caméra refusée, alors « Entrer sans micro ni caméra » ouvre la salle. | `meeting-lobby.component.spec.ts` |
| CA-MTG-019 | EX-MTG-023 | Étant donné le code d'une réunion où l'on n'est pas invité, alors la même réponse que pour un code faux ; le onzième essai répond 429. | `Meeting` |
| CA-MTG-020 | EX-MTG-024 | Étant donné un serveur non réglé, alors `videoReady` est faux, « Rejoindre » n'est pas montré et la planification marche. | `Meeting`, `meetings.component.spec.ts` |
| CA-MTG-021 | EX-MTG-030, 038 | Micro, caméra et main se pilotent au clavier et annoncent leur état ; une coupure affiche l'avis puis le retire. | `meeting-room.component.spec.ts` |
| CA-MTG-022 | EX-MTG-031 | Étant donné un partage en cours, alors un second est refusé avec le nom du présentateur ; sur mobile le bouton manque. | `meeting-room.component.spec.ts` |
| CA-MTG-023 | EX-MTG-032 | Étant donné un agent limité à ses dossiers, quand un collègue présente un autre dossier, alors il lit « Élément hors de vos droits », et le message reçu ne contient que la sorte et le numéro. | `MeetingRoom`, `meeting-room.component.spec.ts` |
| CA-MTG-024 | EX-MTG-033 | Étant donné un participant présent, alors il note une décision ; un invité jamais entré reçoit 403. | `MeetingRoom` |
| CA-MTG-025 | EX-MTG-034 | L'hôte coupe un micro (204) ; un simple participant reçoit 403 ; aucune route ne le rouvre. | `MeetingRoom` |
| CA-MTG-026 | EX-MTG-035 | Quand un message est envoyé, alors aucune requête ne part vers Atlas. | `meeting-room.component.spec.ts` |
| CA-MTG-027 | EX-MTG-036 | « Quitter » laisse la réunion `LIVE` ; « Terminer pour tous » la passe `ENDED` et ferme la salle. | `MeetingRoom`, `meeting-room.component.spec.ts` |
| CA-MTG-028 | EX-MTG-037 | `room_finished` signé passe la réunion `ENDED` ; sans signature, 401 et rien ne change ; reçu deux fois, un seul effet. | `MeetingRoom` |
| CA-MTG-029 | EX-MTG-041 | Un entré, un décliné, un en congé et un silencieux donnent un présent, deux excusés, un absent ; sans aucune entrée, `attendance` reste vide. | `MeetingRoom` |
| CA-MTG-030 | EX-MTG-040, 042 | L'hôte complète après la fin ; un participant reçoit 403 ; un non-invité 404. | `MeetingReport` |
| CA-MTG-031 | EX-MTG-043, 044 | Deux envois simultanés créent une tâche par action ; supprimer une action envoyée répond 409. | `MeetingReport` |
| CA-MTG-032 | EX-MTG-050 | Module coupé : 403 `FEATURE_DISABLED` et pas d'entrée de menu. | `Meeting`, `navigation.spec.ts` |
| CA-MTG-033 | EX-MTG-051 | Aucune route ne rend une ligne marquée d'une autre agence ; comptable, propriétaire et support sont refusés. | `TenantIsolationSweepBackendE2ETest`, `AccountantRightsBackendE2ETest`, `SupportAccessBackendE2ETest`, `Meeting` |
| CA-MTG-034 | EX-MTG-052 | Aucune violation axe sur chaque écran final, clair et sombre. | Parcours 42 |
| CA-MTG-035 | EX-MTG-053 | La liste des réunions ne télécharge pas `livekit-client`. | Parcours 42 |

## 13. Indicateurs

Agences qui tiennent au moins une réunion par semaine ; part des réunions avec une décision ou une action notée ; part des actions devenues tâches et terminées ; part des entrées en salle réussies en moins de 10 secondes. Des chiffres par agence, jamais par personne.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-MTG-01 | Lien Meet ou Teams, ou salle dans Atlas ? | Salle dans Atlas, serveur LiveKit hébergé par nous (ADR 0016) | 2026-12-28 | Adel |
| D-MTG-02 | Qui participe ? | L'équipe seule en version 1 | 2026-12-28 | Adel |
| D-MTG-03 | Motif « Maladie » de la première maquette ? | Retiré : donnée de santé | 2026-12-28 | Adel (plan accepté) |
| D-MTG-04 | Enregistrement ? | Pas en version 1. Demanderait l'accord de chacun, un stockage et une durée | 2026-12-28 | Adel |
| D-MTG-05 | Clients invités par lien ? | Version suivante : salle d'attente, consentement et écran client à spécifier | — | À décider |
| D-MTG-06 | Durée de conservation des comptes rendus et des absences ? | Proposition : 24 mois après la réunion ou l'absence, comme les journaux | — | À décider, avec le juriste |
| D-MTG-07 | Dans quel palier, à quel prix ? | Le serveur de visio a un coût fixe | — | À décider |
| D-MTG-08 | Quand ? | Proposition : après le lancement de mars 2027 (CH-021) | — | À décider |
| D-MTG-09 | Un manager lit-il une réunion de l'administrateur où il n'est pas invité ? | Non : « Occupé » partout, comme pour les rendez-vous (R-RDV-02). Invité, il la lit sans la modifier | 2026-12-28 | Décidé |
