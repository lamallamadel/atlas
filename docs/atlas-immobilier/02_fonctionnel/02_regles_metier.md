# Règles métier (politiques transverses)

> **Statut**: En partie implémenté (AS-IS) + politiques market-ready (TO-BE)  
> **Dernière vérification**: 2026-12-14 (§8 et §9 mis à jour, vague 3)  
> **Source of truth**: Oui (pour les règles transverses)  
> **Dépendances**:  
- `docs/atlas-immobilier/02_fonctionnel/03_referentiels_workflows_modulables.md`  
- `docs/atlas-immobilier/03_technique/09_notifications.md`  
- `docs/atlas-immobilier/03_technique/05_audit_logging_design.md`
- `docs/atlas-immobilier/02_fonctionnel/00_nomenclature_codes.md`

Ce document centralise les règles applicables **à tous les métiers** (vente, location, mandat, projet) afin d’éviter des divergences.

## 1) Workflow dossier (statuts, transitions)

### AS-IS
- Transitions validées côté backend
- Historique des changements de statut (status_history)

### TO-BE (multi-métiers)
- Les statuts/types deviennent des **référentiels tenant-scopés** + workflow configurable par `caseType`.  
  Référence : `03_referentiels_workflows_modulables.md`

### Politiques obligatoires
- `CRM_CLOSED_WON` et `CRM_CLOSED_LOST` sont terminaux (override admin possible)
- Passage vers `CRM_CLOSED_LOST` impose `LOSS_REASON`
- Passage vers `CRM_CLOSED_WON` demande le bien, le prix final et la date (vente, location, mandat ; `DealSaleService`)

## 2) Consentement & communications (AS-IS, 2026-11)

> Réécrit le 2026-11-23 pour refléter le code (`OutboundMessageService`, `DossierWhatsAppService`, `ConsentRequestService`). La règle précédente (« GRANTED requis pour tout envoi ») bloquait la réponse à un client qui écrit en premier, et l’envoi du lien de consentement lui-même.

### Principe
Le consentement est enregistré **par dossier, par canal et par type** (`MARKETING`, `TRANSACTIONNEL`, …). Statuts : `GRANTED`, `DENIED`, `PENDING`, `REVOKED`, `EXPIRED`. Tout refus d’envoi produit une erreur 422 et un audit `BLOCKED_BY_POLICY`.

### Trois situations

| Situation | Exemple | Règle |
|---|---|---|
| Prospection | Pitch d’un bien, relance commerciale, campagne | `MARKETING` **GRANTED** avec preuve d’opt-in double : `doubleOptInConfirmed=true`, `optInTimestamp`, `ipAddress`. Seul le client peut la donner, via le lien de consentement |
| Suivi du dossier | Rappel de RDV, information sur le dossier en cours | `TRANSACTIONNEL` **GRANTED** sur le canal. L’agent peut l’enregistrer lui-même ; la preuve porte `source=AGENT` (`ConsentementService.stampAgentProof`) |
| Réponse au client | Le client a écrit sur WhatsApp il y a moins de 24 h | Aucun accord préalable requis. Refus seulement si `TRANSACTIONNEL` est `DENIED` ou `REVOKED`. Hors fenêtre de 24 h : 409, il faut un template approuvé par Meta |

### Lien de consentement
- L’agent génère un lien (`POST /api/v1/dossiers/{id}/consent-links`), valable quelques jours, et l’envoie au client, en général comme réponse WhatsApp dans la fenêtre de 24 h.
- Le client accepte ou refuse sur une page publique (`/consentement/{token}`). L’acceptation crée le consentement `MARKETING` avec la preuve d’opt-in double (IP, horodatage, user-agent).

### Politique Meta (rappel)
- Un message du client **n’est pas** un opt-in pour des messages proactifs ultérieurs.
- L’opt-in peut être demandé dans la conversation WhatsApp.
- Décisions produit encore ouvertes : autoriser un pitch dans la fenêtre de 24 h d’un message client ; accepter un « OUI » dans la conversation comme opt-in.

## 3) Messages (journalisation + traçabilité)

- Tout message est rattaché à un dossier (case).
- Tout OUTBOUND :
  - respecte les règles de consentement du §2
  - crée un audit event + activity `MESSAGE_LOG`
- Inbound WhatsApp :
  - association dossier (téléphone) + idempotence

## 4) Rendez-vous (RDV)

- Un RDV est rattaché à un dossier ; un créneau sans client est un créneau personnel (`agenda_block`), pas un RDV.
- Création/modification RDV :
  - crée un audit event
  - crée une activity `APPOINTMENT_LOG`
- Règles d'agenda (décisions du 2026-12-28), appliquées par le serveur (`agenda/`) pour l'écran, l'API interne, Atlas IA et Claude/ChatGPT :

| ID | Sujet | Règle |
|---|---|---|
| R-RDV-01 | Agenda des autres | Un agent voit « Occupé » : l'heure et le nom du membre, ni client, ni lieu, ni notes, ni identifiant |
| R-RDV-02 | Manager | Voit et modifie les agents et les managers ; « Occupé » pour l'administrateur |
| R-RDV-03 | Administrateur | Voit et modifie tout, sauf les créneaux personnels |
| R-RDV-04 | Planifier pour un autre | Direction seulement ; un nouveau rendez-vous est toujours confié à quelqu'un, l'auteur par défaut |
| R-RDV-05 | À l'avance | 3 mois au plus ; jamais dans le passé (tolérance de 5 minutes) |
| R-RDV-06 | Horaires | Lundi au samedi, 9 h à 19 h ; la direction peut passer outre après confirmation |
| R-RDV-07 | Durée | 4 heures au plus, dans la même journée |
| R-RDV-08 | Conflit | Bloqué pour tous : même membre, ou même client (même dossier ou même contact) ; deux rendez-vous qui se touchent sont permis |
| R-RDV-09 | Créneau personnel | Sans client, titre visible de son auteur seul, 30 jours au plus, à toute heure |
| R-RDV-10 | Page d'un dossier | Qui peut l'ouvrir voit ses rendez-vous, en lecture seule s'ils ne sont pas à lui |
| R-RDV-11 | Rendez-vous passé | Garde son heure et son agent : seuls le résultat et les notes changent |
| R-RDV-12 | Dossier perdu | Ses rendez-vous à venir et ses tâches sont annulés, les demandes du client déclinées ; plus aucun rendez-vous ne s'y ajoute |
| R-RDV-14 | Client absent | « Absent » se note seulement après la fin du rendez-vous ; il n'est ni à venir ni terminé, et le statut du dossier ne bouge pas |
| R-RDV-13 | Demande du client | Depuis son espace, le client propose dans les mêmes limites que l'agenda : lundi au samedi, 9 h à 19 h, 4 heures, 3 mois |

- Exceptions : une visite réservée en ligne suit les horaires de visite de l'agence ; la vente conclue et la réponse du client par WhatsApp annulent sans contrôle de propriétaire ; l'espace d'un propriétaire particulier n'a pas ces règles.

## 5) Multi-tenancy (isolement)

- Toute donnée est scoped par organisation.
- Aucun endpoint ne doit permettre une fuite inter-tenant.
- Le header `X-Org-Id` (ou mécanisme équivalent) est obligatoire et validé côté backend.

Référence : `docs/atlas-immobilier/03_architecture/08_securite_multi_agence.md`

## 6) Audit & historique

Politiques :
- Toutes les opérations core (dossier, statut, message, rdv, consentement) génèrent un audit event.
- Les changements de statut génèrent status_history + activity `STATUS_CHANGE`.

## 7) Coop Habitat (TO-BE) — règles de gouvernance & cotisation

> **Périmètre** : module “Coop Habitat” (groupement).  
> **Source of truth** : `docs/atlas-immobilier/02_fonctionnel/specs/SF-11_coop_habitat.md`.

### 7.1 FIFO d’allocation (et non FIFO de livraison)
- Le rang FIFO détermine la **priorité d’attribution** d’un lot.
- La livraison dépend des jalons du projet (`COOP_PROJECT`) ; un lot peut être “attribué” avant d’être livrable.

### 7.2 Éligibilité à l’allocation (cut-off)
- Un membre est éligible à l’allocation si :
  - `member_status=ACTIVE`,
  - contributions à jour à la date de cut-off (ex: toutes les échéances <= cut-off confirmées),
  - absence de blocage (litige / suspension), si activé par la gouvernance.

### 7.3 Cotisation croissante (indexation) — règle de transparence
- Toute formule d’indexation doit être :
  - lisible (table d’échéances + explication),
  - versionnée (changement de formule = nouvelle version + notification),
  - tracée (audit + PV si décision collective).

### 7.4 Preuve & audit (obligatoire)
- Toute décision critique doit être justifiée par un document (PV/contrat) attaché et auditée :
  - ouverture/fermeture de collecte,
  - validation d’une allocation,
  - exclusion/remplacement d’un membre,
  - modification des règles financières.

### 7.5 Notifications obligatoires (Choix B)
- Appels de fonds, rappels, allocations et jalons projet déclenchent des notifications outbound (WhatsApp) via Outbox (voir `03_technique/09_notifications.md`).

## 8) Propriétaire et mandat (cas d'usage n°1, TO-BE)

Règles détaillées et numérotées (R-PROP-01 à R-PROP-16) : `02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md` § 6 (et §§ 18-19 pour les phases « vendeur » et « donnée »). Document et signature du mandat : `specs/SF-07_mandat_signature.md` (R-MAN-01 à 04). Principes transverses :
- **Coordonnées du propriétaire** : jamais publiques ; transmises à une agence seulement quand il accepte sa proposition, avec un code à usage unique (preuve tracée).
- **Délégation sans publication** : un propriétaire peut confier son bien à un agent sans jamais le publier ; le bien reste privé jusqu'à l'annonce de l'agence mandatée.
- **Un bien, plusieurs annonces** : toute annonce d'un bien déclaré par un propriétaire porte son `property_id` ; le portail affiche une seule fiche par bien et le contrôle doublon ignore les annonces d'un même bien.
- **Exclusivité** : un mandat exclusif actif suspend l'annonce du propriétaire et interdit toute autre demande ou mandat sur le bien.
- **Annonce douteuse d'un particulier** : un doublon certain ou une fraude présumée n'arrête pas sa demande de publication ; elle part à la modération d'Atlas, qui décide. Le propriétaire est prévenu par message de la validation comme du refus.
- **Affaire conclue** : « Gagné » d'un mandat demande le prix final et la date (l'offre acceptée est proposée). Le mandat se termine avec le dossier, les offres en attente sont retirées, les tâches des conditions suspensives sont closes, et la demande de facture reprend ce prix.
- **Isolation** : les objets qui relient propriétaire et agence (demande, proposition, mandat, messagerie) ne se lisent qu'à travers un service d'accès qui vérifie l'appartenance à l'une des deux organisations (ADR 0005).
- **Modération** : la première annonce d'un propriétaire est validée par la plateforme avant d'être visible.

## 9) Règles propres à un domaine (index)

Les règles numérotées propres à un domaine sont dans sa spec ; elles ne sont pas recopiées ici.

| Domaine | Règles | Spec |
|---|---|---|
| Portail public | R-POR-01 à 07 (dont limites par adresse IP, R-POR-07) | `specs/SF-01_portail_public.md` |
| Vitrine B2B | R-VIT-01 à 03 | `specs/SF-02_vitrine_b2b.md` |
| Publication des annonces | R-ANN-01 à 06 | `specs/SF-05_publication_annonces.md` |
| Propriétaire et bourse aux mandats | R-PROP-01 à 16 | `specs/SF-06_proprietaire_bourse_mandats.md` |
| Document et signature du mandat | R-MAN-01 à 04 | `specs/SF-07_mandat_signature.md` |
| Messagerie WhatsApp et SMS | R-MSG-01 à 05 | `specs/SF-09_messagerie_whatsapp.md` |
| Assistants IA | R-IA-01 à 05 | `specs/SF-10_assistants_ia.md` |
| Amélioration de l'IA | R-IA-06 à 12 | `specs/SF-27_amelioration_ia.md` |
| API publique et espace client | R-API-01, 02 ; R-ECL-01, 02 | `specs/SF-12_api_publique_portail_client.md` |
| Socle des intégrations | R-INT-01 à 10 | `specs/SF-15_socle_integrations.md` |
| Agenda Google et Outlook | R-AGD-01 à 05 | `specs/SF-16_agenda.md` |
| Atlas Meeting (lots 1 à 6 faits, module coupé par défaut) | R-MTG-01 à 12 | `specs/SF-32_atlas_meeting.md` |
| Agents IA (assistant du portail sans IA fait, éteint par défaut ; le reste à faire) | R-AGT-01 à 28 | `specs/SF-33_agents_ia.md` |
| E-mail Gmail et Outlook | R-MEL-01 à 07 | `specs/SF-17_email_gmail_outlook.md` |
| Import des contacts | R-CTC-01 à 04 | `specs/SF-18_import_contacts.md` |
| Fichiers Drive et OneDrive | R-FIC-01 à 03 | `specs/SF-19_fichiers_drive_onedrive.md` |
| API publique ouverte | R-API-03 à 07 | `specs/SF-20_api_publique_zapier_make.md` |
| HubSpot | R-HUB-01 à 04 | `specs/SF-21_hubspot.md` |
| Google Sheets | R-SHT-01 à 03 | `specs/SF-22_google_sheets.md` |
| Slack et Teams | R-COL-01 à 03 | `specs/SF-23_slack_teams.md` |
| Notion | R-NTN-01, 02 | `specs/SF-24_notion.md` |
| Comptabilité de l'agence | R-CPT-01 à 11 | `specs/SF-25_comptabilite_agence.md` |
| Marque blanche | R-MB-01 à 03 | `specs/SF-13_marque_blanche.md` |
