# SF-04 Pipeline démo B2B : de la demande de démo sur la vitrine à la démo gagnée ou perdue

> **Type** : AS-IS + TO-BE  
> **Statut** : Brouillon. Décrit le code et les décisions d'Adel du 2026-12-27 (§ 14) : elles fixent la cible, l'état dit où en est le code. Toutes les exigences sont faites depuis la branche `feat/sf04-pipeline-demo` (2026-12-28).  
> **Source de vérité** : Oui (demande de démo reçue par l'équipe Atlas, pipeline `CRM_LEAD_B2B_DEMO`, statuts `B2B_*`, raisons de perte, écran « Demandes de démo »)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-28, sur la branche `feat/sf04-pipeline-demo` partie de `master` au commit `7803c93` (code et tests lancés, sans lancer l'application)  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-02_vitrine_b2b.md` (pages `/biz` et formulaire de démo)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-03_dossiers_crm.md` (lead, contact, opportunité, conversion, consentement)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-14_parrainage_affiliation.md` (code de parrainage joint à la demande)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-26_console_plateforme.md` (création de l'agence par l'équipe Atlas)
- `docs/atlas-immobilier/02_fonctionnel/08_workflow_b2b_demo.md` et `09_ui_pro_crm_b2b_demo.md` (documents d'origine ; SF-04 les remplace comme référence)
- `docs/adr/0015-modele-client-compte-opportunite.md` (modèle de données)

## 1. En bref

Une agence, un promoteur ou un agent demande une démo sur la vitrine (`/biz/demo`). La demande devient un dossier de type `CRM_LEAD_B2B_DEMO` dans l'organisation de la plateforme, jamais dans une agence. L'équipe Atlas le suit dans l'espace Pro, sur l'écran « Demandes de démo » (`/pro/b2b-demo`), à travers six statuts : Nouvelle demande, Qualifiée, Démo planifiée, Démo réalisée, Gagnée, Perdue.

Le pipeline a son propre workflow système : une démo planifiée exige un rendez-vous, une perte exige une raison, et deux retours en arrière sont réservés aux managers. Comme tout dossier depuis l'ADR 0015, la demande ouvre un lead ; à la sortie de « Nouvelle demande », elle devient un contact et une opportunité de type B2B, sans client ni compte.

État, cible comprise : sur 25 exigences, **25 faites**. Les démos arrivent dans l'organisation Bayteo sur le serveur (EX-DEM-003), une démo perdue annule son rendez-vous à venir (EX-DEM-016) et une démo gagnée propose de créer l'agence (EX-DEM-026). Sur le serveur, il reste à passer la migration V251 à la main (ADR 0007) et à rattacher les comptes de l'équipe à l'organisation `BAYTEO` dans Keycloak.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Visiteur professionnel | aucun (public) | Remplit le formulaire de démo de la vitrine |
| Équipe Atlas | membres de l'organisation de la plateforme (`PRO`) | Reçoit, qualifie, planifie et conclut les démos |
| Manager de l'équipe Atlas | `MANAGER`, `ADMIN` ou `SUPER_ADMIN` | Tout ce que fait l'équipe, plus les deux retours en arrière |
| Commercial Atlas | `SUPER_ADMIN` | Déclare un parrain sur une demande de démo (SF-14) |

## 3. Périmètre

**Inclus :** la réception d'une demande de démo (contrôles, consentement, profil saisi, parrainage, accusé et attribution) ; le workflow `CRM_LEAD_B2B_DEMO` et ses raisons de perte ; ce que le CRM fait de la personne (lead, contact, opportunité B2B) ; l'écran « Demandes de démo » et le détail du dossier ; qui voit ces demandes.

**Exclu :** les pages de la vitrine et le texte du formulaire (SF-02) ; le parrainage au-delà du code joint à la demande (SF-14) ; la demande d'ouverture d'agence `/signup` et la création de l'agence par la console plateforme (SF-26) ; l'abonnement et l'essai (SF-27) ; la vérification « je ne suis pas un robot » sur les formulaires publics (ouverte depuis la revue d'architecture).

## 4. Exigences et parcours

Chaque exigence porte un état : **Fait** (le code fait ce qui est écrit), **Partiel** (une partie manque, dite dans la colonne), **Manquant** (rien dans le code). La preuve est le fichier qui le montre. Les chemins backend partent de `backend/src/main/java/com/example/backend/`, les chemins frontend de `frontend/src/app/`.

### 4.1 La demande arrive

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-DEM-001 | Le formulaire de démo doit demander le nom, l'e-mail, le téléphone, le profil (agence, promoteur, agent, réseau, autre) et la case de consentement. La ville, la taille de l'équipe, le volume d'annonces, l'offre souhaitée, les besoins et un message sont facultatifs. | Fait | `pages/vitrine/demo/demo.component.ts`, `services/vitrine.service.ts` (`submitDemoRequest`) |
| EX-DEM-002 | Une demande de démo doit créer un dossier `CRM_LEAD_B2B_DEMO` au statut `B2B_NEW`, de source `VITRINE`, dans l'organisation de la plateforme, jamais dans une agence. | Fait | `service/PublicLeadService.java` (`requestType == "DEMO"`, organisation `atlas.portal.platform-org-id`), `workflow/DossierWorkflowCatalog.java` (statut initial `B2B_NEW`), `B2bDemoPipelineBackendE2ETest` |
| EX-DEM-003 | En production, les démos doivent arriver dans l'organisation Bayteo, celle où travaille l'équipe (décision D1). | Fait. La migration V251 crée l'organisation `BAYTEO` (type `PLATFORM`, nom « Bayteo ») ; le réglage `atlas.portal.platform-org-id` lit `ATLAS_PLATFORM_ORG_ID`, qui vaut `BAYTEO` sur le serveur et `ORG-001` en développement et en test. La console (*Réglages*, ligne « Organisation de l'équipe Atlas ») dit s'il est rempli. Les comptes de l'équipe doivent porter `org_id = BAYTEO` dans Keycloak pour voir les demandes. | `V251__Demo_organization_and_agency_link.sql`, `application.yml`, `infra/docker-compose.yml`, `infra/.env.example`, `platform/PlatformSettingsStatus.java` (`DEMO_ORG`) |
| EX-DEM-004 | Le profil saisi (ville, profil, taille de l'équipe, volume d'annonces, offre, besoins) doit être gardé sur le dossier, en champs pour l'écran et en texte dans les notes (décision D5). | Fait | `PortalLeadRequest.DemoDetails`, `dossier.lead_details` (V162), `PublicLeadService.buildNotes` |
| EX-DEM-005 | Le serveur doit refuser une demande sans case de consentement (`CONSENT_REQUIRED`) ou sans téléphone ni e-mail (`CONTACT_REQUIRED`). | Fait | `PublicLeadService` |
| EX-DEM-006 | Le consentement doit être enregistré comme accord transactionnel (être recontacté, pas de prospection), avec sa preuve : texte, version `PUBLIC_CONTACT_V1`, adresse IP, navigateur. Il est porté par le lead, puis par le contact à la conversion (SF-03, décision D2). | Fait | `PublicLeadService.recordContactConsent`, `deals/DealConversionService.java` (`stampConsent`, `attachConsents`) |
| EX-DEM-007 | Le formulaire public doit être limité par adresse IP : 5 envois par minute et 30 par heure. | Fait | `filter/RateLimitFilter.java` (`isPortalForm`), `config/RateLimitConfig.java` |
| EX-DEM-008 | Un code de parrainage joint à la demande doit être transmis au parrainage, une fois la demande validée. | Fait | `PublicLeadService` (`ReferralLeadSubmitted`), SF-14 |
| EX-DEM-009 | L'accusé de réception au demandeur et l'attribution à un membre de l'équipe doivent suivre les réglages de l'organisation de la plateforme (module d'accusé, file partagée ou tour de rôle). Sans attribution, la demande reste dans la file partagée. | Fait | `service/LeadAcknowledgementService.java`, `service/LeadRoutingService.java` (`PortalLeadCreatedEvent`) |

### 4.2 Le pipeline

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-DEM-010 | Le pipeline doit avoir six statuts : Nouvelle demande (`B2B_NEW`), Qualifiée (`B2B_QUALIFIED`), Démo planifiée (`B2B_SCHEDULED`), Démo réalisée (`B2B_DONE`), Gagnée (`B2B_WON`), Perdue (`B2B_LOST`). | Fait | `DossierWorkflowCatalog` (`B2B_STATES`), `service/ReferentialSeedingService.java` (libellés) |
| EX-DEM-011 | Les passages en avant doivent suivre l'ordre Nouvelle demande, Qualifiée, Démo planifiée, Démo réalisée, Gagnée. Tout statut ouvert peut passer à Perdue. Un saut non prévu doit être refusé (400). | Fait | `DossierWorkflowCatalog` (`B2B_TRANSITIONS`), `B2bDemoPipelineBackendE2ETest` |
| EX-DEM-012 | Les retours de Qualifiée à Nouvelle demande et de Démo réalisée à Démo planifiée doivent être réservés aux managers. | Fait | `DossierWorkflowCatalog` (`MANAGERS`), `SystemTransitionGuardTest` |
| EX-DEM-013 | Le passage à Démo planifiée doit exiger un rendez-vous non annulé sur le dossier. Démo réalisée attend l'heure de ce rendez-vous, sans exiger qu'il soit marqué réalisé. | Fait | `DossierWorkflowCatalog` (`requires: appointment`, `startedAppointment`), `B2bDemoPipelineBackendE2ETest` |
| EX-DEM-014 | Le passage à Perdue doit exiger une raison du référentiel `B2B_LOST_REASON` : sans réponse, pas de budget, ne correspond pas, concurrent choisi, pas le bon moment, autre. Une raison d'un autre référentiel est refusée. | Fait | `DossierWorkflowCatalog.lossReasonCategory`, `ReferentialSeedingService`, `B2bDemoPipelineBackendE2ETest` |
| EX-DEM-015 | Chaque changement de statut doit être gardé dans l'historique et le fil d'activité du dossier. | Fait | `service/DossierStatusTransitionService.java`, `08_workflow_b2b_demo.md` (écarts) |
| EX-DEM-016 | Le rendez-vous de démo doit être annulé tout seul quand la demande passe à Perdue (décision D2). | Fait. Comme pour tout dossier perdu, les rendez-vous à venir sont annulés dans la transaction du passage ; un rendez-vous déjà passé reste. La règle existait déjà pour la projection `LOST`, que `B2B_LOST` donne ; elle a maintenant son test. | `workflow/LostDossierCleanup.java`, `B2bDemoPipelineBackendE2ETest` (`lostDemo_cancelsItsComingAppointment`) |

Gagnée et Perdue sont finales : aucun passage n'en sort (`B2B_TRANSITIONS`). Le document d'origine prévoyait aussi un passage « Replanifier » : déplacer le rendez-vous suffit, et le code ne l'a pas ajouté.

### 4.3 La personne et l'affaire

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-DEM-017 | La demande doit ouvrir un lead à sa création. À la sortie de Nouvelle demande, elle doit devenir un contact et une opportunité de type B2B, la personne ayant le rôle de prospect. | Fait | `DealConversionService` (`BEFORE_CONVERSION` contient `B2B_NEW`, `OpportunityEntity.Kind.B2B`) |
| EX-DEM-018 | Une démo gagnée ne doit ouvrir ni client ni compte : il n'y a pas d'honoraires d'agence. | Fait | `DealConversionService.accountKind` (aucun compte pour le type B2B) |
| EX-DEM-019 | Les demandes de démo ne doivent pas se mêler au travail d'agence : pas de formulaire de vente ni de carte acheteur, pas de projet ni de biens dans le détail, pas de place dans le parcours client des agences. | Fait | `deals/DealSaleService.java` (`requireBuyer`), `components/dossier-status-card.component.ts` (`isBuyer`), `pages/dossiers/dossier-detail.component.ts` (`seeksProperty`), `learning/JourneyService.java` |

### 4.4 Les écrans

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-DEM-020 | Le menu « Demandes de démo » ne doit apparaître que si l'organisation a au moins une demande de démo. | Fait | `layout/navigation.ts` (`hasB2bDemos`), `layout/app-layout.component.ts` |
| EX-DEM-021 | L'écran `/pro/b2b-demo` doit montrer un tableau à six colonnes, une par statut, et rien d'autre pour l'instant : ni vue en liste, ni score, ni repère de rendez-vous (décision D3). Chaque carte donne le nom, la ville, le profil, les besoins, l'agent ou « À attribuer » et la date de la demande ; un clic ouvre le dossier. | Fait | `pages/b2b-demo/b2b-demo.component.ts`, `b2b-demo.component.spec.ts` |
| EX-DEM-022 | Les passages de statut doivent se faire dans le détail du dossier, qui ne montre que les passages permis et demande la raison de perte ou le rendez-vous quand il le faut. | Fait | `components/dossier-status-card.component.ts`, `GET /api/v1/dossiers/{id}/transitions`, `PATCH /api/v1/dossiers/{id}/status` |
| EX-DEM-023 | Retirée : pas de vue en liste pour l'instant (décision D3). Le document d'écran d'origine la prévoyait. | — | `09_ui_pro_crm_b2b_demo.md` (vue « Liste ») |

### 4.5 Accès et suites

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-DEM-024 | Seuls les membres de l'organisation de la plateforme doivent voir les demandes de démo ; aucune agence ne les voit. | Fait | isolation par organisation (`OrgScope`), `PortalLeadMultiAgencyBackendE2ETest` |
| EX-DEM-025 | Le parrainage doit s'appuyer sur le pipeline : une demande déjà au stade Démo planifiée ou au-delà avant le premier clic ne donne pas de récompense, et le commercial choisit la demande parmi les dernières démos. | Fait | `referral/ReferralAttributionService.java` (`DEMO_SCHEDULED_OR_LATER`, `demoRequests`), `ReferralBackendE2ETest` |
| EX-DEM-026 | Quand une démo passe à Gagnée, Atlas doit proposer de créer l'agence, avec une fiche préremplie depuis la demande (nom, contact, ville, profil). L'agence n'est créée qu'après confirmation par l'équipe (décision D4). | Fait. Le détail d'une démo gagnée montre une carte « L'agence de cette démo » : le bouton « Créer l'agence » ouvre le formulaire de la console (`/plateforme/agences/nouvelle?demo=<id>`) rempli avec le prénom et le nom de la personne, son e-mail (contact et connexion), son téléphone et la ville. Le formulaire de démo ne demande pas le nom de l'agence : il reste à saisir. L'agence n'existe qu'après l'envoi du formulaire ; elle garde le lien vers la démo et une copie du profil (D5), visible sur sa fiche. Une démo ne crée qu'une agence ; ensuite la carte mène à sa fiche. Seul un `SUPER_ADMIN` crée une agence (SF-26, décision D7) : le reste de l'équipe lit sur la carte qu'un super-administrateur s'en charge. | `platform/DemoAgencyService.java`, `platform/AgencyCreationService.java` (`demoDossierId`), `components/b2b-demo/demo-agency-card.component.ts`, `pages/plateforme/agence-nouvelle.component.ts`, `pages/plateforme/agence.component.ts`, `DemoAgencyBackendE2ETest` |

### UC-DEM1 — Une agence demande une démo, puis signe

1. Un directeur d'agence remplit le formulaire de démo sur la vitrine.
2. Atlas crée un dossier « Nouvelle demande » dans l'organisation de la plateforme, garde le consentement, l'attribue selon les réglages et envoie l'accusé si le module est actif.
3. Un membre de l'équipe Atlas le qualifie : la personne devient un contact avec une opportunité B2B.
4. Il fixe un rendez-vous dans le dossier, puis le passe à Démo planifiée, puis à Démo réalisée.
5. L'agence signe : le dossier passe à Gagnée. Le détail du dossier propose de créer l'agence ; un super-administrateur ouvre le formulaire prérempli de la console, saisit le nom de l'agence, vérifie le reste et confirme (EX-DEM-026). L'agence démarre avec son essai et le profil de la demande sur sa fiche.

```mermaid
stateDiagram-v2
  [*] --> B2B_NEW
  B2B_NEW --> B2B_QUALIFIED
  B2B_QUALIFIED --> B2B_SCHEDULED: rendez-vous exigé
  B2B_SCHEDULED --> B2B_DONE
  B2B_DONE --> B2B_WON
  B2B_NEW --> B2B_LOST: raison exigée
  B2B_QUALIFIED --> B2B_LOST: raison exigée
  B2B_SCHEDULED --> B2B_LOST: raison exigée
  B2B_DONE --> B2B_LOST: raison exigée
  B2B_QUALIFIED --> B2B_NEW: manager
  B2B_DONE --> B2B_SCHEDULED: manager
  B2B_WON --> [*]
  B2B_LOST --> [*]
```

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-DEM-01 | Une demande de démo va à l'organisation de la plateforme, jamais à une agence (R-VIT-01). | `PublicLeadService` |
| R-DEM-02 | Le statut ne change que par un passage du workflow `CRM_LEAD_B2B_DEMO` ; un statut de l'ancien enum est refusé sur ce type. | `DossierWorkflowCatalog`, `B2bDemoPipelineBackendE2ETest` (`legacyEnumStatusIsRefusedOnAB2bDossier`) |
| R-DEM-03 | Démo planifiée exige un rendez-vous non annulé ; Perdue exige une raison `B2B_LOST_REASON`. | `DossierWorkflowCatalog` |
| R-DEM-04 | Les deux retours en arrière sont réservés aux managers ; Gagnée et Perdue sont finales. | `DossierWorkflowCatalog` |
| R-DEM-05 | Le consentement d'une demande est transactionnel : il autorise à recontacter la personne au sujet de sa demande, pas à lui envoyer des campagnes. | `PublicLeadService` |
| R-DEM-06 | Une démo convertie donne une opportunité B2B, jamais de client ni de compte. | `DealConversionService` |

## 6. Données

| Donnée | Où | Note |
|---|---|---|
| Type et statut | `dossier.case_type = CRM_LEAD_B2B_DEMO`, `dossier.status_code = B2B_*` | ADR 0004 |
| Profil saisi | `dossier.lead_details` (V162) : `city`, `actorType`, `teamSize`, `listingVolume`, `desiredPlan`, `needs` (10 au plus) | Aussi en texte dans `dossier.notes` |
| Personne | `lead` (source `VITRINE`), puis `contact` et `opportunity` (`kind = B2B`) | SF-03 |
| Consentement | `consentement` (`TRANSACTIONNEL`, `GRANTED`, preuve en métadonnées), porté par le lead puis le contact | SF-03, décision D2 |
| Raisons de perte | référentiel `B2B_LOST_REASON` (6 codes) | `ReferentialSeedingService` |
| Organisation de l'équipe | `organization` `BAYTEO`, type `PLATFORM` (V251) | Réglage `ATLAS_PLATFORM_ORG_ID` |
| Agence née d'une démo | `organization.demo_dossier_id` (unique : une agence par démo) et `organization.demo_profile` (copie du profil) (V251) | Décisions D4 et D5 |

## 7. Rôles et droits

| Action | Visiteur | Membre de l'équipe Atlas | Manager de l'équipe Atlas | `SUPER_ADMIN` |
|---|---|---|---|---|
| Demander une démo | Oui | — | — | — |
| Voir les demandes et les faire avancer | Non | Oui | Oui | Oui |
| Retour à Nouvelle demande ou à Démo planifiée | Non | Non | Oui | Oui |
| Déclarer un parrain sur une demande | Non | Non | Non | Oui |
| Créer l'agence d'une démo gagnée | Non | Non | Non | Oui |

Le rôle « commercial » du document d'origine (`SALES`) n'existe pas : toute l'équipe fait avancer les démos, et c'est la décision d'Adel pour l'instant (D6).

## 8. API

| Appel | Usage |
|---|---|
| `POST /api/v1/portal/leads` (public, `requestType = DEMO`) | Envoyer une demande ; répond 201 `{"status":"RECEIVED"}` |
| `GET /api/v1/dossiers?caseType=CRM_LEAD_B2B_DEMO` | Lister les demandes (écran, 500 au plus, les plus récentes d'abord) |
| `GET /api/v1/dossiers/{id}/transitions` | Passages permis, avec ce qu'ils exigent et les raisons de perte |
| `PATCH /api/v1/dossiers/{id}/status` | Changer le statut (`statusCode`, `lossReason`) |
| `GET /api/v1/admin/agencies/from-demo/{dossierId}` (`SUPER_ADMIN`) | Fiche proposée pour l'agence d'une démo (`won`, contact, ville, profil ; `name` toujours vide) et l'agence déjà créée (`agencyOrgId`) ; 404 `DEMO_NOT_FOUND` hors démo de la plateforme |
| `POST /api/v1/admin/agencies` avec `demoDossierId` (`SUPER_ADMIN`) | Créer l'agence d'une démo gagnée ; 409 `DEMO_NOT_WON` ou `DEMO_AGENCY_EXISTS`, rien n'est créé |

## 9. Écrans

| Écran | Route | Ce qu'il fait |
|---|---|---|
| Formulaire de démo | `/biz/demo` | Recueille la demande (SF-02) |
| Demandes de démo | `/pro/b2b-demo` (l'ancien `/b2b-demo` y renvoie) | Tableau à six colonnes, en lecture ; un clic ouvre le dossier |
| Détail du dossier | `/pro/dossiers/:id` | Statut et passages, rendez-vous, notes (avec le profil saisi), historique ; une démo gagnée montre la carte « L'agence de cette démo » |
| Créer une agence | `/plateforme/agences/nouvelle?demo=<id>` | Formulaire de la console prérempli depuis la démo (SF-26) |
| Fiche d'une agence | `/plateforme/organisations/:orgId` | Carte « Profil à la demande de démo » et lien vers la démo |

Le document d'écran d'origine prévoyait la route `/crm/b2b-demo`, une vue en liste et un panneau de détail à onglets ; le code utilise le détail de dossier commun.

## 10. Notifications

- Accusé de réception au demandeur, si le module d'accusé est actif pour l'organisation de la plateforme (`LeadAcknowledgementService`).
- Attribution d'un membre de l'équipe selon le réglage de distribution des leads (`LeadRoutingService`).
- Aucune alerte propre aux démos.

## 11. Conformité et sécurité

- Consentement transactionnel avec sa preuve (loi 09-08, CNDP), sans prospection.
- Formulaire public limité par adresse IP ; pas encore de vérification « je ne suis pas un robot ».
- Isolation par organisation : une agence ne voit jamais une demande de démo.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-DEM-01 | EX-DEM-002, 004 | Étant donné une demande de démo de la vitrine avec un profil, alors un dossier `CRM_LEAD_B2B_DEMO` au statut Nouvelle demande existe dans l'organisation de la plateforme, avec le profil, et la liste par type le montre. | `B2bDemoPipelineBackendE2ETest` (`vitrineDemoRequest_keepsTheAgencyProfile_andListsByCaseType`) |
| CA-DEM-02 | EX-DEM-011 | Étant donné une demande nouvelle, quand on la passe directement à Gagnée, alors c'est refusé (400). | `B2bDemoPipelineBackendE2ETest` |
| CA-DEM-03 | EX-DEM-013 | Étant donné une demande qualifiée sans rendez-vous, quand on la passe à Démo planifiée, alors c'est refusé ; avec un rendez-vous, c'est accepté. | `B2bDemoPipelineBackendE2ETest` |
| CA-DEM-04 | EX-DEM-014 | Étant donné une démo réalisée, quand on la passe à Perdue sans raison ou avec une raison d'agence, alors c'est refusé ; avec `B2B_LOST_TIMING`, c'est accepté. | `B2bDemoPipelineBackendE2ETest` |
| CA-DEM-05 | EX-DEM-012 | Étant donné un agent sans rôle de manager, quand il ramène une demande qualifiée à Nouvelle demande, alors c'est refusé. | `B2bDemoPipelineBackendE2ETest`, `SystemTransitionGuardTest` |
| CA-DEM-06 | EX-DEM-021 | Étant donné des demandes à plusieurs statuts, alors chaque carte est dans la colonne de son statut avec le profil de l'agence ; sans demande, un état vide s'affiche. | `b2b-demo.component.spec.ts` |
| CA-DEM-07 | EX-DEM-017, 018 | Étant donné une demande qualifiée, alors un contact et une opportunité B2B existent ; une fois gagnée, aucun client ni compte n'existe. | Aucun test dédié trouvé (règle dans `DealConversionService`) |
| CA-DEM-08 | EX-DEM-003 | Étant donné le serveur de production, alors les demandes arrivent dans l'organisation Bayteo. | Aucun test automatique : réglage du serveur (`infra/docker-compose.yml`) et migration V251 ; la console dit si le réglage est rempli |
| CA-DEM-09 | EX-DEM-016 | Étant donné une démo planifiée avec un rendez-vous, quand elle passe à Perdue, alors le rendez-vous est annulé. | `B2bDemoPipelineBackendE2ETest` (`lostDemo_cancelsItsComingAppointment`) |
| CA-DEM-10 | EX-DEM-026 | Étant donné une démo qui passe à Gagnée, alors Atlas propose la création de l'agence avec une fiche préremplie, et rien n'est créé sans confirmation. | `DemoAgencyBackendE2ETest`, `demo-agency-card.component.spec.ts`, `agence-nouvelle.component.spec.ts`, `agence.component.spec.ts` |

## 13. Indicateurs

- Demandes de démo reçues par semaine, et part arrivée jusqu'à Démo planifiée.
- Part des démos réalisées qui sont gagnées.
- Raisons de perte, par fréquence.
- Délai entre la demande et le premier passage à Qualifiée.

## 14. Décisions

Adel a tranché les six questions de la première version le 2026-12-27. Les exigences concernées décrivent désormais la cible ; leur état dit où en est le code sur la branche `feat/sf04-pipeline-demo`. Adel a tranché la question D7 le 2026-12-28. Aucune question ouverte.

| ID | Question | Décision | Exigence | Date | Par |
|---|---|---|---|---|---|
| D1 | Quelle organisation reçoit les démos en production ? | « Organization Bayteo » : l'organisation Bayteo | EX-DEM-003 | 2026-12-27 | Adel |
| D2 | Annuler le rendez-vous d'une démo perdue ? | « L'annuler » | EX-DEM-016 | 2026-12-27 | Adel |
| D3 | Vue en liste, score et repère de rendez-vous ? | « Tableau seul » | EX-DEM-021, 023 | 2026-12-27 | Adel |
| D4 | Démo gagnée et création de l'agence ? | « Proposer la création » : fiche préremplie, créée après confirmation | EX-DEM-026 | 2026-12-27 | Adel |
| D5 | Où reste le profil saisi ? | « Sur le dossier » | EX-DEM-004 | 2026-12-27 | Adel |
| D6 | Qui fait avancer les démos ? | « Toute l'équipe » : pas de rôle commercial pour l'instant | § 7 | 2026-12-27 | Adel |
| D7 | Qui crée l'agence d'une démo gagnée ? | « 1 » : le super-administrateur seul, comme toute création d'agence (SF-26) ; le reste de l'équipe fait avancer la démo (D6) et voit qu'un super-administrateur crée l'agence | EX-DEM-026, § 7 | 2026-12-28 | Adel |
