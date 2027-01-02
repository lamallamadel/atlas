# Nomenclature des codes (référentiels & workflows)

> **Statut**: TO-BE (contrat stable), aligné sur le code pour les annonces, les signalements, le pipeline démo B2B et les paliers  
> **Dernière vérification**: 2026-12-14, sur `master` au commit `7a93ba0` (vague 3 : absorbe `12_referential_freeze_mvp.md`, archivé)  
> **Source of truth**: Oui (nomenclature des codes stockés en base)  
> **Objectif**: garantir la cohérence des référentiels (`*_code`) et des transitions (workflows), sans enums “hardcodés”.

## 1) Portée

Cette nomenclature s’applique à tous les champs de type **code** persistés (ex: `case_type_code`, `status_code`, `reason_code`, `media_type_code`, etc.).

- Les codes sont **stables** et versionnés (changement = migration de données).
- Les libellés (FR/AR/EN) sont **descriptions** et traduisibles, sans impact sur la logique.
- Les transitions autorisées sont décrites dans:
  - `docs/atlas-immobilier/02_fonctionnel/03_referentiels_workflows_modulables.md`
  - `docs/atlas-immobilier/03_technique/06_workflow_dossier_state_machine.md`

## 2) Conventions globales

- Format: `MAJUSCULES` + `_` (underscore), pas d’espace.
- Pas d’accents, pas de tirets.
- Un code ne doit **jamais** changer de sens.
- Les préfixes reflètent le **domaine** (annonce, transaction, crm, coop, modération, etc.).
- Les listes ci-dessous sont la **vérité** pour les codes attendus (MVP + extensions).

## 3) `dict_type` (types de référentiels)

Le système de référentiels en base utilise `dict_type` pour regrouper des codes dans un même dictionnaire.

Valeurs autorisées (contrat):

  - `CASE_TYPE`, `CASE_STATUS`, `ANN_STATUS`, `TX_TYPE`
  - `APPOINT_TYPE`, `APPOINT_STATUS`, `APPT_CONFIRM_STATUS`, `MOD_STATUS`
  - `REPORT_REASON`, `REPORT_STATUS`, `CONSENT_TYPE`, `CONSENT_SOURCE`
  - `MEDIA_TYPE`, `DOC_TYPE`, `PAY_METHOD`, `ACTIVITY_TYPE`
  - `CHANNEL_TYPE`, `LEAD_SOURCE`, `NEED_TYPE`, `PLAN_TYPE`, `PUBLICATION_CHANNEL`, `B2B_LOST_REASON`

> Note: `ACTIVITY_TYPE` et `CHANNEL_TYPE` sont introduits dès maintenant pour cadrer l’évolution “messages & activités”.

---

# 4) Annonces (Listings)

## 4.1 `TX_TYPE` (type de transaction)
  - `TX_SALE`, `TX_RENT`

- `TX_SALE`: vente
- `TX_RENT`: location longue durée (par défaut).  
  Extension possible (V1.5) via nouveau code (ex: `TX_SHORT_STAY`) si besoin.

## 4.2 `ANN_STATUS` (statut annonce)
  - `ANN_DRAFT`, `ANN_PUBLISHED`, `ANN_SUSPENDED`, `ANN_ARCHIVED`

- `ANN_DRAFT`: brouillon (non visible public)
- `ANN_PUBLISHED`: publié (visible public)
- `ANN_SUSPENDED`: suspendu (modération / fraude / litige)
- `ANN_ARCHIVED`: archivé (fin de vie, non public)

> **Code (2026-12-14)** : l’enum `AnnonceStatus` vaut `DRAFT`, `PUBLISHED`, `SUSPENDED`, `ARCHIVED` ; `ACTIVE` et `PAUSED` restent lus comme alias dépréciés.

### 4.2 bis Transitions d’annonce (`POST /api/v1/annonces/{id}/transitions`)

| Code | De → vers | Condition |
|---|---|---|
| `ANN_T_PUBLISH` | DRAFT → PUBLISHED | Critères de qualité bloquants remplis (photos minimum, qualité, politique de confiance) ; sinon 400 |
| `ANN_T_SUSPEND` | PUBLISHED → SUSPENDED | `reasonCode` obligatoire (`MOD_*`) |
| `ANN_T_ARCHIVE` | DRAFT, PUBLISHED, SUSPENDED → ARCHIVED | — |

Une transition interdite depuis le statut courant renvoie 409. Détail : `specs/SF-05_publication_annonces.md`.

### 4.2 ter `MOD_REASON` (motif de suspension)
  - `MOD_SUSPECT_FRAUD`, `MOD_ILLEGAL_CONTENT`, `MOD_DUPLICATE_LISTING`, `MOD_OTHER`

## 4.3 `MEDIA_TYPE` (médias annonce)
  - `MEDIA_DELETE`, `MEDIA_IMAGE`, `MEDIA_UPLOAD`

- `MEDIA_IMAGE`: image (MVP)
- Extensions possibles: `MEDIA_FLOORPLAN`, `MEDIA_VIDEO`, `MEDIA_DOC` (si ajout futur)

---

# 5) Dossier (CRM / Case)

## 5.1 `CASE_TYPE` (type de dossier)

> Un dossier (“case”) représente un processus dans le temps (lead, mandat, transaction, coop, etc.).  
> Les workflows sont **chargés par caseType**.

Codes standard (contrat):

  - `COOP_ALLOCATION`, `COOP_ALLOCATION_CASE`, `COOP_GROUP`
  - `COOP_MEMBER`, `COOP_PROJECT`, `CRM_LEAD`
  - `CRM_LEAD_BUY`, `CRM_LEAD_RENT`, `CRM_LEAD_B2B_DEMO`, `CRM_MANDATE`
  - `CRM_PROPERTY_LISTING`, `CRM_RENTAL_TRANSACTION`, `CRM_SALE_TRANSACTION`

Notes:
- `CRM_LEAD`, `CRM_LEAD_BUY`, `CRM_LEAD_RENT`: lead immobilier (générique / achat / location)
- `CRM_MANDATE`: mandat (si géré)
- `CRM_PROPERTY_LISTING`: mise en vente/location d’un bien par l’agence (si distinct)
- `CRM_SALE_TRANSACTION` / `CRM_RENTAL_TRANSACTION`: transaction structurée (phase post-lead)
- `COOP_*`: domaine Coop Habitat (module)

## 5.2 `CASE_STATUS` (statuts CRM)

### 5.2.1 Pipeline “MVP” (statuts cœur)
  - `CRM_NEW`, `CRM_CONTACTED`, `CRM_SCREENING`, `CRM_QUALIFIED`
  - `CRM_VISIT_PLANNED`, `CRM_VISIT_DONE`, `CRM_OFFER_RECEIVED`, `CRM_NEGOTIATION`
  - `CRM_SIGNING_SCHEDULED`, `CRM_DELIVERY`, `CRM_CLOSED_WON`, `CRM_CLOSED_LOST`
  - `CRM_ON_HOLD`, `CRM_REJECTED`, `CRM_ARCHIVED`

- Terminaux par défaut:
  - `CRM_CLOSED_WON`
  - `CRM_CLOSED_LOST`

### 5.2.2 Statuts étendus (richesse doc existante)
Ces statuts existent dans la documentation et restent valides. Leur usage exact dépend du workflow associé au `case_type_code`.

  - `CRM_APPROVED`, `CRM_ARCHIVED`, `CRM_BUILDING`, `CRM_CLOSED_LOST`
  - `CRM_CLOSED_WON`, `CRM_COMPROMISE_SIGNED`, `CRM_CONTACTED`, `CRM_CONTRACTING`
  - `CRM_COUNTER_OFFER`, `CRM_DELIVERY`, `CRM_DESIGN`, `CRM_DISQUALIFIED`
  - `CRM_DOCS_RECEIVED`, `CRM_DOCS_REQUESTED`, `CRM_FEASIBILITY`, `CRM_FINANCING`
  - `CRM_FOLLOW_UP`, `CRM_IDEA`, `CRM_INVESTOR_CASE`, `CRM_LISTED`
  - `CRM_LOSS_NO_RESPONSE`, `CRM_MANDATE`, `CRM_MANDATE_PENDING`, `CRM_MANDATE_RENT`
  - `CRM_MANDATE_SALE`, `CRM_MANDATE_SIGNED`, `CRM_NEGOTIATION`, `CRM_NEW`
  - `CRM_NO_SHOW`, `CRM_OFFER_RECEIVED`, `CRM_OFFER_REQUESTED`, `CRM_ON_HOLD`
  - `CRM_OWNER_LEAD`, `CRM_PAUSED`, `CRM_PERMITS`, `CRM_PROJECT_CONSTRUCTION`
  - `CRM_PROJECT_RENOVATION`, `CRM_PROPERTY_LISTING`, `CRM_QUALIFIED`, `CRM_REASSIGNED`
  - `CRM_REJECTED`, `CRM_RENTAL_TRANSACTION`, `CRM_SALE_TRANSACTION`, `CRM_SCREENING`
  - `CRM_SIGNING_IN_PROGRESS`, `CRM_SIGNING_SCHEDULED`, `CRM_SUPPORT_DISPUTE`, `CRM_TRIAGED`
  - `CRM_UNREACHABLE`, `CRM_VALUATION_DONE`, `CRM_VISIT_DONE`, `CRM_VISIT_PLANNED`
  - `CRM_WON_SIGNED`

#

### 5.2.X Pipeline B2B Demo (biz → pro)

  - `B2B_NEW`, `B2B_QUALIFIED`, `B2B_SCHEDULED`, `B2B_DONE`, `B2B_WON`, `B2B_LOST`

- `B2B_NEW`: demande de démo reçue (vitrine `/biz`)
- `B2B_QUALIFIED`: qualification effectuée
- `B2B_SCHEDULED`: démo planifiée (RDV associé)
- `B2B_DONE`: démo réalisée
- `B2B_WON`: client signé / onboarding
- `B2B_LOST`: prospect perdu (raison obligatoire)

Transitions (`CRM_LEAD_B2B_DEMO`) :

| Code | De → vers | Champ requis |
|---|---|---|
| `B2B_T_QUALIFY` | NEW → QUALIFIED | `qualification.notes` |
| `B2B_T_SCHEDULE` | QUALIFIED → SCHEDULED | `appointment` |
| `B2B_T_RESCHEDULE` | SCHEDULED → SCHEDULED | `appointment.startsAt` |
| `B2B_T_MARK_DONE` | SCHEDULED → DONE | `appointment.status=DONE` |
| `B2B_T_WIN` | DONE → WON | — |
| `B2B_T_LOSE` | NEW, QUALIFIED, SCHEDULED, DONE → LOST | `lostReasonCode` (§5.9) |

Les écrans prennent `GET .../transitions` comme source des actions possibles ; l’API valide strictement les champs requis.

# 5.3 `ACTIVITY_TYPE` (timeline / activités)
  - `ACT_APPOINTMENT_LOG`, `ACT_DOCUMENT_LOG`, `ACT_MESSAGE_LOG`, `ACT_NOTE`
  - `ACT_STATUS_CHANGE`, `ACT_SYSTEM`, `ACT_TASK`

- `ACT_STATUS_CHANGE` correspond à l’action “changement de statut” (auditée)
- `ACT_MESSAGE_LOG` journalise une interaction (WhatsApp click / appel / email) — MVP via tracking
- `ACT_SYSTEM` est réservé aux événements automatiques (ex: déduplication, SLA breach)

## 5.4 `CHANNEL_TYPE` (canal)
  - `CHAN_WHATSAPP`, `CHAN_SMS`, `CHAN_EMAIL`, `CHAN_PHONE`


# 5.5 `LEAD_SOURCE` (provenance)

  - `WHATSAPP`, `PHONE_CALL`, `SMS`, `EMAIL`, `WEBSITE`, `WALK_IN`, `REFERRAL`, `PARTNER`
  - `FACEBOOK`, `INSTAGRAM`, `AVITO`, `MUBAWAB`, `OTHER`
  - À ajouter au référentiel (utilisés ou spécifiés, absents de la base) : `PORTAIL`, `VITRINE`, `BIZ_DEMO_FORM`, `BIZ_CONTACT_FORM`

> Aligné le 2026-11-23 sur la base (seed V15) : les sources n’ont **pas** de préfixe `LEAD_SOURCE_`, le `dict_type` suffit à les distinguer. Le front envoie aujourd’hui `PORTAIL` et `VITRINE`, absents du référentiel.



## 5.6 `NEED_TYPE` (besoins B2B/B2C)

  - `NEED_PORTAL`, `NEED_CRM`, `NEED_APPOINTMENTS`, `NEED_TRUST`
  - `NEED_DEVELOPERS`, `NEED_RENTALS`, `NEED_FINANCING`
  - `NEED_PROPERTY_MGMT`, `NEED_CONCIERGE`

## 5.7 `PLAN_TYPE` (paliers commerciaux)

  - Code (enum `billing.Plan`, 2026-12-14) : `ESSENTIEL`, `AGENCE`, `RESEAU`. Prix et sièges : `specs/SF-08_modules_paliers.md`.
  - Anciens codes `PLAN_PRO_STARTER`, `PLAN_PRO_GROWTH`, `PLAN_PROMOTER` : abandonnés, ne plus les utiliser.

## 5.8 `PUBLICATION_CHANNEL` (canal de publication)

  - `PUB_PUBLIC_WEB` (portail public ; domaine pas encore choisi)
  - `PUB_AGENCY_PAGE` (vitrine agence)
  - `PUB_PROMOTER_PAGE` (vitrine promoteur)

## 5.9 `B2B_LOST_REASON` (raisons perte B2B)

  - `B2B_LOST_NO_RESPONSE`, `B2B_LOST_NO_BUDGET`, `B2B_LOST_NOT_FIT`
  - `B2B_LOST_COMPETITOR`, `B2B_LOST_TIMING`, `B2B_LOST_OTHER`
---

# 6) RDV / Visites

## 6.1 `APPOINT_TYPE`
  - `APPOINT_VISIT`, `APPOINT_CALL`

## 6.2 `APPOINT_STATUS`
  - `APPOINT_SCHEDULED`, `APPOINT_DONE`, `APPOINT_NO_SHOW`, `APPOINT_CANCELLED`

## 6.3 `APPT_CONFIRM_STATUS` (option avancée)
  - `APPT_PENDING`, `APPT_CONFIRMED`, `APPT_REJECTED`, `APPT_LATE`
  - `APPT_WAIVED`

> `APPT_*` est utilisé pour un sous-processus de confirmation / réponse / présence (utile V1+).

---

# 7) Modération & signalements

## 7.1 `MOD_STATUS` (statut modération)
  - `MOD_APPROVED`, `MOD_DECIDED`, `MOD_PENDING`, `MOD_REJECTED`
  - `MOD_SUSPENDED`

- `MOD_PENDING`: en attente
- `MOD_APPROVED`: approuvé
- `MOD_REJECTED`: rejeté
- `MOD_SUSPENDED`: suspendu

## 7.2 `REPORT_REASON` (raison signalement)
  - `REPORT_FRAUD`, `REPORT_INCORRECT_INFO`, `REPORT_DUPLICATE`, `REPORT_SPAM`, `REPORT_OTHER` (codes utilisés par le portail et le backend, 2026-12-14 ; `REPORT_WRONG_INFO` abandonné)

## 7.3 `REPORT_STATUS` (cycle de vie signalement)
  - Code : `OPEN`, `CLOSED`. À la clôture, une résolution : `DISMISSED` (l’annonce reste en ligne) ou `ANNONCE_SUSPENDED`.
  - `REPORT_IN_REVIEW` : non implémenté.

---

# 8) Consentements

## 8.1 `CONSENT_TYPE`
  - `CONSENT_CONTACT`, `CONSENT_MARKETING`

## 8.2 `CONSENT_SOURCE`
  - `CONSENT_SRC_FORM`, `CONSENT_SRC_IMPORT`, `CONSENT_SRC_API`

---

# 9) Documents & paiements (extensions encadrées)

## 9.1 `DOC_TYPE` (document log / preuves)
  - `DOC_PV`, `DOC_CONTRACT`, `DOC_PAYMENT_PROOF`
  - `DOC_IDENTITY`, `DOC_OTHER`

## 9.2 `PAY_METHOD` (moyen de paiement — Coop / gestion)
  - `PAY_METHOD_BANK_TRANSFER`, `PAY_METHOD_CASH`, `PAY_METHOD_CARD`
  - `PAY_METHOD_CHECK`, `PAY_METHOD_OTHER`

---

# 10) Coop Habitat — codes (module)

## 10.1 Entités (`entity_type`)
- `COOP_GROUP`
- `COOP_PROJECT`
- `COOP_MEMBER`
- `COOP_ALLOCATION` / `COOP_ALLOCATION_CASE`

## 10.2 Statuts — Groupes
  - `COOP_GROUP_ALLOCATION_RUNNING`, `COOP_GROUP_CANCELLED`, `COOP_GROUP_COMPLETED`
  - `COOP_GROUP_FORMATION`, `COOP_GROUP_FUNDING_CLOSED`, `COOP_GROUP_FUNDING_OPEN`
  - `COOP_GROUP_KYC_READY`, `COOP_GROUP_THRESHOLD_REACHED`

## 10.3 Statuts — Projets
  - `COOP_PROJECT_BUILDING`, `COOP_PROJECT_CANCELLED`, `COOP_PROJECT_CLOSED`
  - `COOP_PROJECT_CONTRACTING`, `COOP_PROJECT_DELIVERY`, `COOP_PROJECT_HANDOVER`
  - `COOP_PROJECT_LAND_SECURED`, `COOP_PROJECT_MILESTONE_REACHED`, `COOP_PROJECT_PERMITS`

## 10.4 Statuts — Membres
  - `COOP_MEMBER_ACTIVE`, `COOP_MEMBER_CASE`, `COOP_MEMBER_DEFAULT_PAYMENT`
  - `COOP_MEMBER_EXCLUDED`, `COOP_MEMBER_EXITED`, `COOP_MEMBER_IN_DEFAULT`
  - `COOP_MEMBER_PENDING_KYC`, `COOP_MEMBER_SUSPENDED`

## 10.5 Statuts — Allocation
  - `COOP_ALLOCATION_ASSIGNED`, `COOP_ALLOCATION_CASE`, `COOP_ALLOC_APPROVED`
  - `COOP_ALLOC_ASSIGNED`, `COOP_ALLOC_CANCELLED`, `COOP_ALLOC_ELIGIBILITY_CHECK`
  - `COOP_ALLOC_PROPOSED`, `COOP_ALLOC_SIGNED`

## 10.6 Événements / sous-types utiles (non exhaustif)
- `COOP_CALL_FOR_FUNDS_SENT`
- `COOP_PAYMENT_DECLARED`
- `COOP_PAYMENT_VERIFIED`
- `COOP_PROJECT_MILESTONE_REACHED`
- `COOP_DEFAULT_FOLLOWUP`

---

# 10 bis) Propriétaire et mandats (cas d'usage n°1, TO-BE)

Spec : `02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md`. Codes plateforme (non tenant-scopés) : ils portent sur des objets inter-organisations.

## 10b.1 `ORG_TYPE` (type d'organisation)
  - `AGENCY` : agence ou agent indépendant
  - `OWNER` : organisation personnelle d'un propriétaire (un membre)
  - `PLATFORM` : organisation de l'éditeur (vitrine Biz, démos B2B)

## 10b.2 `PUBLISHER_KIND` (qui publie l'annonce)
  - `OWNER`, `AGENCY`

## 10b.3 `MREQ_STATUS` (demande d'accompagnement)
  - `MREQ_DRAFT`, `MREQ_OPEN`, `MREQ_AWARDED`, `MREQ_EXPIRED`, `MREQ_CANCELLED`

## 10b.3 bis `MREQ_VISIBILITY` (portée de la demande)
  - `MREQ_OPEN_MARKET` : dans la bourse, visible des agences de la zone
  - `MREQ_DIRECT` : adressée à une seule agence, hors bourse

## 10b.4 `MPROP_STATUS` (proposition d'agence)
  - `MPROP_SENT`, `MPROP_SHORTLISTED`, `MPROP_ACCEPTED`, `MPROP_DECLINED`, `MPROP_WITHDRAWN`, `MPROP_EXPIRED`

## 10b.5 `MANDATE_TYPE`
  - `MANDATE_SIMPLE` : plusieurs agences possibles, le propriétaire peut vendre lui-même
  - `MANDATE_EXCLUSIVE` : une seule agence pendant la durée du mandat

## 10b.6 `MANDATE_STATUS`
  - `MANDATE_PENDING_SIGNATURE`, `MANDATE_ACTIVE`, `MANDATE_COMPLETED`, `MANDATE_TERMINATED`, `MANDATE_EXPIRED`

## 10b.7 `MANDATE_END_REASON`
  - `MANDATE_END_DEAL_BY_AGENCY`, `MANDATE_END_DEAL_BY_OWNER`, `MANDATE_END_DEAL_BY_OTHER`
  - `MANDATE_END_OWNER_WITHDREW`, `MANDATE_END_AGENCY_WITHDREW`, `MANDATE_END_NOT_SIGNED`, `MANDATE_END_FRAUD`

## 10b.8 `OWNER_SERVICE` (services attendus / proposés)
  - `SVC_VALUATION`, `SVC_PHOTOS`, `SVC_VISITS`, `SVC_NEGOTIATION`, `SVC_LEGAL_FOLLOWUP`, `SVC_TENANT_SCREENING`, `SVC_RENTAL_MANAGEMENT`

## 10b.9 `COMMISSION_PAYER`
  - `PAYER_OWNER`, `PAYER_CLIENT`, `PAYER_SHARED`

## 10b.10 `CASE_TYPE` utilisés
  - `CRM_MANDATE_SALE`, `CRM_MANDATE_RENT` : dossier créé dans l'agence à l'acceptation d'une proposition (pipeline : `CRM_MANDATE_PENDING` → `CRM_MANDATE_SIGNED` → `CRM_LISTED` → transaction)
  - `CRM_LEAD_BUY`, `CRM_LEAD_RENT` : leads reçus directement par un propriétaire, dans son organisation

## 10b.11 `ANN_STATUS` — motif de suspension ajouté
  - `MANDATE_EXCLUSIVE` : annonce du propriétaire suspendue pendant un mandat exclusif

---

# 11) Feature keys (modules activables)

Les clés de feature flags suivent la convention:
- `core.*` (socle)
- `module.*` (modules)
- `addon.*` (options monétisées)

Le catalogue réel est l’enum `entitlement/Feature` (24 clés au 2026-12-14), décrit dans `specs/SF-08_modules_paliers.md`. Les exemples ci-dessous sont en partie TO-BE (seuls `module.trust.basic` et `module.mandate_marketplace` existent dans le code).

Exemples:
- `module.trust.basic`
- `module.trust.kyc`
- `module.developers`
- `module.financing`
- `module.rentals`
- `module.invest`
- `module.neighborhoods`
- `module.pm`
- `module.concierge`
- `module.cobuy`
- `module.mandate_marketplace` (bourse aux mandats, cas d'usage n°1)

## 11 bis) Intégrations des utilisateurs (TO-BE, SF-15)

- `INTEGRATION_STATUS` : `CONNECTEE`, `INCOMPLETE`, `EN_ERREUR`, `A_RECONNECTER`, `DECONNECTEE`, `SUSPENDUE`.
- `INTEGRATION_PROVIDER` : `GOOGLE`, `MICROSOFT`, `HUBSPOT`, `SLACK`, `NOTION`.
- `INTEGRATION_PRODUCT` : `CALENDAR`, `MAIL`, `CONTACTS`, `FILES`, `CRM`, `SHEETS`, `CHAT`, `NOTES`.
- `INTEGRATION_SCOPE` : `USER` (connexion personnelle), `ORG` (connexion d'agence).
- Clé d'option existante : `addon.integrations` (dans le code, jamais vérifiée à ce jour).

> **Code** : l'agenda utilise ces valeurs depuis la reprise par le socle (V208) ; l'ancienne table `calendar_connection` est supprimée (V240).

## 11 ter) Comptabilité de l'agence (TO-BE, SF-25)

- `INTEGRATION_PROVIDER` complété : `ODOO`, `HISAB` ; `INTEGRATION_PRODUCT` complété : `ACCOUNTING` (connexion d'agence, `ORG`).
- `FEE_REQUEST_KIND` : `INVOICE`, `CREDIT_NOTE`.
- `FEE_REQUEST_STATUS` : `DRAFT`, `READY`, `ISSUING`, `ISSUED`, `PARTIALLY_PAID`, `PAID`, `CREDITED`, `REVIEW`, `CANCELLED`.
- `CLIENT_PAYMENT_METHOD` : `TRANSFER`, `CARD`, `CHEQUE`, `CASH`.
- `ACCOUNTING_SYNC_STATUS` : `PENDING`, `IN_PROGRESS`, `SYNCED`, `FAILED`, `MANUAL_REVIEW`, `CANCELLED`.
- `ACCOUNTING_REJECTION` : `INVALID_ICE`, `PARTNER_DUPLICATE`, `PERIOD_LOCKED`, `TAX_NOT_MAPPED`, `TAX_MISMATCH`, `TOTALS_MISMATCH`, `JOURNAL_NOT_MAPPED`, `PRODUCT_NOT_MAPPED`, `ORIGINAL_NOT_POSTED`, `OVERPAYMENT`, `ACCESS_DENIED`, `MISSING_FIELD`, `UNKNOWN_BUSINESS`.
- `VAT_RATE` : `0`, `7`, `10`, `14`, `20` (en pourcentage).
- Rôle proposé : `ACCOUNTANT` (comptable de l'agence, D-CPT-12).

## 11 quater) Atlas Meeting (SF-32 ; codes en base depuis V259)

- Module : `module.meeting`, coupé par défaut.
- `MEETING_STATUS` : `PLANNED`, `LIVE`, `ENDED`, `CANCELLED`.
- `MEETING_REPLY` : `PENDING`, `ACCEPTED`, `DECLINED`.
- `MEETING_ATTENDANCE` : `PRESENT`, `EXCUSED`, `ABSENT` ; vide quand personne n'est entré dans la salle.
- `MEETING_LINK_KIND` : `ANNONCE`, `DOSSIER`.
- `ABSENCE_REASON` : `LEAVE` (Congé), `TRAINING` (Formation), `OTHER` (Autre). Aucun motif de santé.

## 11 quinquies) Agents IA (TO-BE, SF-33)

Seul `ASSISTANT` existe dans le code (lot A0). Les autres codes sont à créer, lot par lot ; aucun n'est en base.

- `AGENT_KEY` : `PORTAL`, `FOLLOW_UP`, `VALUATION`, `SYNDICATION`.
- `AGENT_STATE` : `ON`, `ON_NO_AI`, `OFF`, `WAITING`, `BLOCKED`.
- `AGENT_BLOCKER` : `MODULE_OFF`, `PLAN`, `AI_ANNEX`, `WHATSAPP_NOT_LINKED`, `TEMPLATE_NOT_APPROVED`, `AI_QUOTA`, `READ_ONLY`, `SUSPENDED`.
- `FOLLOW_UP_STATUS` : `PROPOSED`, `ACTIVE`, `PAUSED`, `STOPPED`, `DONE`, `DISMISSED`.
- `FOLLOW_UP_STOP` : `REPLY`, `VISIT`, `STAGE_CHANGED`, `CLOSED`, `OPT_OUT`, `MANUAL`, `ORG_BLOCKED`.
- Étape d'un plan de suivi : catégorie `FOLLOW_UP`, `OTHER_LISTINGS` ; statut `PLANNED`, `SENT`, `POSTPONED`, `SKIPPED`, `FAILED`.
- `LISTING_ALERT_KIND` : `MISSING_FIELD`, `PHOTOS`, `DUPLICATE`, `PRICE_OUTLIER`, `FEED_STALE`, `SOLD_STILL_PUBLISHED`, `NO_REQUEST_30D` ; statut d'une alerte : `OPEN`, `FIXED`, `IGNORED`.
- Estimation : périmètre `DISTRICT`, `CITY` ; fiabilité `GOOD`, `MEDIUM`, `LOW`.
- Modules : `module.agent.portal`, `module.agent.follow_up`, coupés par défaut ; `module.agent.syndication` et `module.agent.valuation`, ouverts par défaut depuis la livraison de leur agent IA.
- Fonctions d'IA (`ai/AiFunction`) : `PORTAL`, `ESTIMATE`, `SYNDICATION`.
- Type de demande d'un lead : `ASSISTANT` (lot A0).

---

# 12) Règles de validation associées (rappel)

1) Un workflow `COOP_*` ne référence que des statuts `COOP_*`.  
2) Les terminaux CRM par défaut: `CRM_CLOSED_WON`, `CRM_CLOSED_LOST`.  
3) Les actions sensibles (publication annonce, réassignation lead, décision modération, exports) génèrent un `AuditEvent`.  
4) Tout code introduit doit être ajouté ici + référencé dans les dictionnaires et workflows.
