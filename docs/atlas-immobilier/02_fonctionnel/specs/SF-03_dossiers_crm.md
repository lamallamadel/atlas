# SF-03 Dossiers et CRM : une personne, une affaire, un compte, et un dossier où se fait le travail

> **Type** : AS-IS + TO-BE  
> **Statut** : Brouillon. Décrit le modèle défini par Adel (ADR 0015) et le code ; ne le redessine pas. Décisions d'Adel du 2026-12-27 au § 14 : elles fixent la cible, l'état dit où en est le code.  
> **Source de vérité** : Oui (objets du CRM et leurs liens, cycle de vie du dossier, conversion, rôles, campagnes, imports de leads et de contacts, droits d'accès, consentement rattaché à la personne, écrans CRM)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-28, sur `master` au commit `09620a1` et la branche de l'import guidé (lecture du code, tests E2E H2)  
> **Dépendances** :  
- `docs/adr/0015-modele-client-compte-opportunite.md` (modèle de données, décisions d'Adel du 2026-12-26 et du 2026-12-27)
- `docs/adr/0004-modele-unique-statut-dossier.md` (statut du dossier : `case_type` et `status_code`), `docs/adr/0005-proprietaire-organisation-personnelle-et-mandat.md` (objets partagés entre organisations), `docs/adr/0007-flyway-en-production.md` (migrations à la main)
- `docs/atlas-immobilier/02_fonctionnel/03_referentiels_workflows_modulables.md` (référentiels et workflows par type)
- `docs/atlas-immobilier/02_fonctionnel/00_nomenclature_codes.md` (types et statuts)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md` (bourse aux mandats), `SF-18_import_contacts.md` (Google et Outlook), `SF-25_comptabilite_agence.md` (honoraires), `SF-31_qualite_des_donnees.md` (doublons, import simulé, corbeille)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-04_pipeline_demo_b2b.md` (pipeline des démos)

## 1. En bref

Le CRM d'Atlas sépare quatre questions que le dossier portait seul avant l'ADR 0015 : **qui** (le contact, et sa société), **pour quoi** (le lead, puis l'opportunité), **ce que l'agence gère après la signature** (le client et ses comptes) et **où se fait le travail** (le dossier). Le dossier reste l'écran où l'agent travaille : statut, workflow, agent, messages, tâches, rendez-vous. Il ne stocke plus ni nom ni téléphone : il les lit sur la personne.

Les règles d'Adel du 2026-12-26 sont la base. Quatre écarts, inscrits dans l'ADR 0015 et confirmés par lui le même jour, l'emportent sur la première version de ses réponses : un objet client entre le compte et les contacts ; un compte ouvert à la conclusion et non à Qualifié ; une campagne d'origine facultative sur le lead ; un espace client atteint par le contact.

État avec l'import guidé (décision D7, codé le 2026-12-28), cible comprise : sur 46 exigences, **45 faites, 0 partielle, 1 manquante**. Il ne reste que l'import des contacts Google et Outlook (EX-CRM-029), spécifié dans SF-18.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent | `AGENT` (`PRO`) | Crée et suit ses dossiers, change leur statut, ajoute des personnes, choisit une personne proposée, importe des contacts, inscrit des contacts à une campagne |
| Manager | `MANAGER` | Tout ce que fait l'agent, plus : réattribuer, valider les passages soumis à accord, créer les campagnes et leur envoyer des messages, voir les contacts confidentiels |
| Administrateur d'agence | `ADMIN` | Tout ce qui précède, plus : archiver et restaurer un dossier, régler « mes dossiers », publier les workflows de l'agence |
| Propriétaire | `OWNER` | Confie un bien par la bourse (SF-06) ; n'entre jamais dans le CRM de l'agence |
| Client final | aucun | Ouvre son espace client par un lien rattaché à son contact |

## 3. Périmètre

**Inclus :** les objets lead, contact, société, campagne, opportunité, client, compte, bien et dossier, et leurs liens ; les types et statuts de dossier, le workflow, la conversion ; les rôles d'une personne dans une affaire ; le mandat vu comme opportunité ; les campagnes ; l'import CSV de leads, l'import de contacts seuls et l'import guidé qui doit les remplacer ; l'isolation entre agences, « mes dossiers », les contacts confidentiels ; le consentement rattaché à la personne ; les écrans Dossiers, Contacts, Clients et comptes, Campagnes, Relances.

**Exclu :** le pipeline des démos B2B en détail (SF-04) ; la bourse aux mandats et la signature (SF-06, SF-07) ; les honoraires et la comptabilité (SF-25) ; l'import Google Contacts et Outlook (SF-18) ; les doublons, la simulation d'import, la fusion et la corbeille (SF-31) ; la gestion locative au-delà du contrat de gestion (V1.5, hors ADR 0015) ; les fonctions IA du dossier (SF-10).

## 4. Exigences et parcours

Chaque exigence porte un état : **Fait** (le code fait ce qui est écrit), **Partiel** (une partie manque, dite dans la colonne), **Manquant** (rien dans le code). La preuve est le fichier ou la migration qui le montre.

### 4.1 Objets et liens

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-CRM-001 | Le dossier doit être une enveloppe typée : type obligatoire, statut, workflow, agent. Le nom, le téléphone, l'e-mail et le détail de la personne ne doivent pas y être stockés ; ils sont lus sur la personne. Les critères de recherche, les notes et le score restent sur le dossier : le lead les atteint par son dossier (décision D6). | Fait | V236 (`case_type` NOT NULL), V231 (colonnes `lead_*` retirées), `entity/Dossier.java` (`@Formula`, `searchCriteria`, `notes`, `score`), `deals/DossierIdentity.java` |
| EX-CRM-002 | Chaque demande doit avoir son lead, et un seul dossier par lead. La source de la demande doit rester sur le lead. | Fait | V225 (`lead`, `uk_dossier_lead`), `DealConversionService.openLead` |
| EX-CRM-003 | Le lead doit pointer vers le contact dès que la personne est connue : à la conversion, ou quand l'agent choisit une personne déjà connue. Atlas propose une personne connue, il ne la rattache jamais seul. | Fait | `lead.contact_id` (V225), `DealConversionService.convert` et `chooseContact`, `PUT /api/v1/dossiers/{id}/deal/contact` |
| EX-CRM-004 | Une même personne doit pouvoir être lead plusieurs fois (une demande par lead). | Fait | Aucune unicité sur `lead.contact_id` (V225) |
| EX-CRM-005 | La campagne d'origine du lead doit être facultative : un appel, un WhatsApp ou une demande du portail n'en ont pas. L'agent la pose sur la carte du dossier ; un mandat n'en a pas. | Fait | `lead.campaign_id` (V225), `PUT /api/v1/dossiers/{id}/deal/campaign` (409 pour un mandat) |
| EX-CRM-006 | Un contact doit pouvoir exister sans lead : par l'import de contacts, ou quand l'agent ajoute une personne à un dossier (elle devient contact tout de suite, même avant Qualifié). | Fait | `listingimport/ContactImportService.java`, `DealConversionService.takeContact`, ADR 0015 (décision du 2026-12-26) |
| EX-CRM-007 | Un contact doit pouvoir avoir plusieurs opportunités et une opportunité plusieurs contacts. Le rôle de chaque personne (acheteur, vendeur, locataire, bailleur, propriétaire, notaire, banque, avocat, agent) doit être écrit à un seul endroit, avec ses dates. | Fait | `contact_opportunity` (V225), `partie_prenante` (V232 : `contact_id`, `role`, `started_at`, `ended_at`), V236 (rôle retiré de `contact_opportunity`) |
| EX-CRM-008 | Un contact doit pouvoir être rattaché à une société (raison sociale, ICE, RC). Une seule société par contact ; ICE de 15 chiffres, unique dans l'agence. | Fait | `contact.societe_id` (V225), `CompanyService`, `PUT /api/v1/contacts/{id}/company` |
| EX-CRM-009 | Un client doit relier un ou plusieurs contacts, chacun avec un rôle : titulaire, cotitulaire, représentant. Un couple forme un seul client ; une société peut être cliente. | Fait | `customer`, `customer_contact` (V225), `CustomerContactEntity.Role` |
| EX-CRM-010 | Un compte doit appartenir à une seule opportunité et à un seul client, et porter le bien, un type (vente, achat, gestion, location) et un état. Une opportunité peut ouvrir plusieurs comptes (bailleur et locataire, vendeur et acheteur). | Fait | `account` (V225 : `opportunity_id` NOT NULL, `uk_account (opportunity_id, customer_id, kind)`), `AccountEntity.Kind` |
| EX-CRM-011 | Le compte doit suivre le cycle Ouvert → Actif → Suspendu → Clos (§ 6.3). Un compte de vente ou d'achat se clôt quand les honoraires sont réglés ; un paiement annulé le rouvre. | Fait | `PeopleService` (passages autorisés), `POST /api/v1/accounts/{id}/status`, `DealConversionService.feesChanged` |
| EX-CRM-012 | Un contact doit pouvoir être inscrit à plusieurs campagnes, et une campagne avoir zéro ou plusieurs contacts et zéro ou plusieurs leads. Un contact confidentiel ne doit jamais être inscrit. | Fait | `campaign_contact` (V225, `uk_campaign_contact`), `CampaignService`, `PUT|DELETE /api/v1/campaigns/{id}/contacts/{contactId}` |
| EX-CRM-013 | La fiche contact doit avoir un bouton « Archiver », et « Désarchiver » pour revenir en arrière (décision D8). Un contact, un client ou un compte lié à une facture, un consentement ou un contrat s'archive ; la base refuse de le supprimer. | Fait | `POST /api/v1/contacts/{id}/archive` et `/restore`, `GET /api/v1/contacts?archived=true`, `PeopleService.archive`, `pages/contacts/contact-detail.component.ts` (boutons), `pages/contacts/contacts.component.ts` (vue « Archivés »), `PersonLinksBackendE2ETest` |

### 4.2 Types, statuts et workflow du dossier

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-CRM-014 | Chaque type de dossier doit avoir son workflow : celui publié par l'agence s'il existe, sinon le modèle système (§ 6.2). Les passages permis doivent se lire par `GET /api/v1/dossiers/{id}/transitions`. | Fait | `workflow/DossierWorkflowCatalog.java`, `WorkflowDefinition`, `DossierService` (transitions), page Règles et modèles (`/pro/workflow-admin`, ADMIN) |
| EX-CRM-015 | Le statut doit rester sur le dossier seul : ni le lead, ni l'opportunité, ni le compte ne portent le statut du travail (ADR 0004). | Fait | `dossier.case_type`, `dossier.status_code` ; l'état d'une opportunité est lu sur son dossier (`GET /api/v1/opportunities?state=`) |
| EX-CRM-016 | Le statut doit suivre le travail : un appel noté « Joint » sur un dossier nouveau le passe en qualification, un rendez-vous à venir en visite planifiée, sauf si les règles de l'agence refusent le passage ou demandent un manager. | Fait | `workflow/DossierProgress.java` |
| EX-CRM-017 | Une perte doit proposer les raisons du référentiel du type de dossier ; une raison donnée doit en faire partie. La raison n'est exigée que si le workflow l'exige (démo B2B). | Fait | `DossierService.validateLossReason`, `WorkflowValidationService` (`requires`), message `INVALID_LOSS_REASON` |
| EX-CRM-018 | « Gagné » d'un acheteur ou d'un locataire doit passer par le formulaire de vente : bien (ou aucun dans Atlas), prix final en MAD et date gardés sur l'opportunité ; annonce archivée et visites à venir annulées si l'agent le coche. Réponse 202 quand un manager doit valider. | Fait | `deals/DealSaleService.java`, `GET|POST /api/v1/dossiers/{id}/sale`, V239 |
| EX-CRM-019 | Un passage que les règles de l'agence soumettent à accord doit attendre la validation d'un manager (« Passages à valider »). | Fait | `workflow/approval/StatusChangeApprovalService.java` |

### 4.3 Conversion

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-CRM-020 | Quand un dossier quitte « Nouveau » et « En qualification » (Qualifié, ou directement un statut plus loin, comme Visite planifiée), le lead doit donner un contact et une opportunité, dans le même dossier (`dossier.opportunity_id`). Les personnes déjà ajoutées au dossier sans contact reçoivent celui-ci, et les consentements suivent. Ce comportement est voulu (décision D5). | Fait | `DealConversionService.onStatus`, `sync`, `convert`, `BEFORE_CONVERSION` |
| EX-CRM-021 | Une personne déjà connue (même téléphone ou même e-mail) doit être proposée à l'agent, jamais fusionnée par Atlas : un couple partage souvent un téléphone. | Fait | `DealView.candidates`, `PUT /api/v1/dossiers/{id}/deal/contact` |
| EX-CRM-022 | Le compte doit s'ouvrir à la conclusion, et le client se créer s'il n'existe pas : affaire gagnée pour un achat (compte achat) ou une location (compte location), mandat signé pour un mandat (compte vente ou gestion). Une démo B2B n'ouvre aucun compte. Une affaire perdue clôt ses comptes. | Fait | `DealConversionService.accountKind`, `openAccount`, `closeAccounts` |

### 4.4 Mandat et bien

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-CRM-023 | Le mandat doit être une opportunité de type mandat ; le propriétaire y est un contact avec le rôle propriétaire, connu du dossier dès le début (`dossier.contact_id`), vide tant qu'il est anonyme. | Fait | V230, `DealConversionService.openOwner`, `OpportunityEntity.Kind.MANDATE` |
| EX-CRM-024 | Le bien doit appartenir à ses propriétaires, jamais à l'agence. Chaque propriétaire a sa quote-part et ses dates ; le total des parts en cours ne doit pas dépasser 100 %, vérifié par la base et toujours par l'écran (décision D4). | Fait sur PostgreSQL. H2 (tests, développement) garde le contrôle du code. | V247 (`trg_bien_proprietaire_total`, migration PostgreSQL), `EntrustedPropertyService` (verrou du bien) |
| EX-CRM-025 | Un bien confié hors de la bourse doit pouvoir être suivi : origine papier ou verbale sur l'opportunité, propriétaire anonyme (« Bien confié à l'agence »), contact confidentiel possible, aucun message ni invitation envoyé au propriétaire. | Fait | `EntrustedPropertyService`, `/api/v1/annonces/{id}/entrustment`, `OpportunityEntity.Origin`, `DealConversionService.UNNAMED_OWNER` |
| EX-CRM-026 | La base doit garantir qu'un mandat pointe vers un bien qui existe (`mandate.property_id`) et qu'une annonce pointe vers un mandat qui existe (`annonce.mandate_id`). Les deux liens restent facultatifs : la clé ne vérifie qu'un lien rempli (décision D1). | Fait pour les deux clés. Les autres colonnes sans clé (`fee_invoice_request.mandate_id`, `mandate_document.mandate_id`, `mandate_signature.mandate_id`, `visit_booking.annonce_id`, `annonce_report.annonce_id`) ne sont pas dans cette décision. | V246 (`fk_annonce_mandate`, `fk_mandate_property`, liens vidés gardés dans `cleared_link`), `PersonLinksBackendE2ETest` |

### 4.5 Imports

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-CRM-027 | L'import CSV de leads actuel crée un lead et un dossier par ligne valide, par la création ordinaire. Pour un téléphone déjà présent sur un dossier ouvert : `SKIP` ignore la ligne, `OVERWRITE` met à jour ce dossier, `CREATE_NEW` crée quand même un dossier. Il sera remplacé par le bouton « Leads » de l'import guidé (EX-CRM-040). | Fait. Remplacé à l'écran par le bouton « Importer des leads » de l'import guidé (aperçu, simulation, e-mail comparé). L'ancienne route sans correspondance des colonnes reste pour les appels existants, sans écran. | `listingimport/LeadFileImportService.java`, `POST /api/v1/leads/import` avec `mapping` ; `service/LeadImportService.java` sans |
| EX-CRM-028 | L'import de contacts doit créer des contacts sans dossier, après un aperçu : même nom et même téléphone ou e-mail = ligne ignorée ; coordonnées connues sous un autre nom = autre personne, avec avertissement. Aucun consentement n'est déduit, aucun message n'est envoyé. | Fait | `listingimport/ContactImportService.java`, `POST /api/v1/contacts/import[/preview]`, bouton « Importer » de `/pro/contacts` |
| EX-CRM-029 | Les contacts Google (compte Gmail du membre) et Outlook doivent pouvoir être importés en contacts. | Manquant. Aucun code ; spécifié dans SF-18 (vague B). | — |

#### Import guidé (cible, décision D7 du 2026-12-27)

Adel juge l'import actuel trop pauvre pour le nombre d'objets (contacts, leads, sociétés, comptes, clients). La cible ci-dessous remplace l'import CSV de leads et étend l'import de contacts. La normalisation des téléphones, la comparaison des e-mails, la simulation et le bilan viennent de SF-31 (lot 1). Tout est codé le 2026-12-28 ; la corbeille de SF-31 (lot 2) n'existant pas encore, l'annulation archive ce que l'import a créé (EX-CRM-045).

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-CRM-039 | Atlas doit proposer quoi importer : contacts seuls, contacts avec leur société, et créer ou non un dossier par ligne. | Fait. La fenêtre d'import des contacts propose « Avec leur société » et « Créer un dossier par ligne » (qui passe à l'import de leads). Les colonnes Société et ICE rattachent la personne à sa société, reprise (même ICE, sinon même nom) ou créée une seule fois pour le fichier. Pour un lead, qui n'a pas encore de contact (D2), la société est notée sur le lead et reportée sur le contact à la qualification. | `listingimport/ImportCompanies.java`, `ContactImportService`, `LeadFileImportService`, `DealConversionService.convert`, `GuidedImportBackendE2ETest.ca039_*` |
| EX-CRM-040 | Des boutons d'import à part doivent exister pour les sociétés, les leads et les dossiers. | Fait. *Contacts* : « Importer » sur l'onglet Contacts, « Importer des leads » sur l'onglet Leads, « Importer des sociétés » sur l'onglet Sociétés ; *Dossiers* : « Importer » crée des dossiers du type choisi (acquéreur, locataire, mandat de vente ou de location). | `CompanyImportService` (`/api/v1/companies/import`), `LeadFileImportService` (`caseType`), `contacts.component.ts`, `dossiers.component.ts`, `GuidedImportBackendE2ETest.ca040_*` |
| EX-CRM-041 | Un doublon (même téléphone ou même e-mail qu'une fiche existante) doit apparaître dans l'aperçu, et l'agent doit décider pour chacun. | Fait. La simulation nomme la fiche connue de chaque ligne (`match`), y compris des coordonnées connues sous un autre nom ; l'agent choisit pour la ligne Compléter, Ignorer, Remplacer (administrateur seul, Q-QDD-03) ou « Autre personne », et la simulation est refaite. | `ImportRun.modeFor`, `rowModes`, `GuidedImportBackendE2ETest.ca041_*` |
| EX-CRM-042 | Le consentement (loi 09-08) doit être « à recueillir » par défaut. L'agent peut le déclarer pour tout le fichier, en disant son origine. | Fait. Sans déclaration, aucun accord n'est noté. Avec elle (origine, canaux, usage), chaque personne créée par l'import reçoit un accord par canal, avec le texte de la déclaration comme preuve (`IMPORT_DECLARATION_V1`, auteur, date, fichier). Une personne déjà connue garde ses choix. Aucun message n'est envoyé. | `GuidedImport.declare`, `ConsentProof.importDeclaration`, `GuidedImportBackendE2ETest.ca042_*` |
| EX-CRM-043 | Un fichier modèle doit être proposé, et tout fichier accepté : Atlas reconnaît les colonnes, l'agent corrige leur correspondance. | Fait. « Télécharger le fichier modèle » donne un CSV dont Atlas reconnaît chaque colonne ; tout autre fichier Excel ou CSV reste accepté. | `templateCsv` (`listing-import-api.service.ts`), `*ImportField.suggest` |
| EX-CRM-044 | Les erreurs doivent se corriger dans l'aperçu quand c'est possible ; les lignes restantes reviennent dans un fichier d'erreurs. | Fait. Une ligne refusée garde ses cellules ; la simulation les montre à corriger, et l'import relit le fichier avec les corrections. Le bilan propose le fichier d'erreurs : colonnes d'origine, ligne et motif. | `ImportTable.corrected`, `errorsCsv`, `GuidedImportBackendE2ETest.ca044_*` |
| EX-CRM-045 | Un import entier doit pouvoir s'annuler en un clic pendant 14 jours ; ce qu'il a créé part à la corbeille (SF-31). | Fait autrement, en attendant la corbeille (SF-31, lot 2), comme décidé par Adel (§ 14, Q2) : « Annuler l'import », dans le bilan et dans « Imports récents », archive les contacts et les dossiers créés (ce qui se défait) et efface une société créée que plus rien n'utilise. Une fiche modifiée depuis, ou un dossier qui porte une pièce ou un rendez-vous à venir, est gardé et nommé. Ce qui a été complété sur des fiches connues n'est pas défait. | V252 (`import_job_record`, `cancelled_at`), `ImportCancelService`, `POST /api/v1/imports/{id}/cancel`, `GuidedImportBackendE2ETest.ca11_*` |
| EX-CRM-046 | Seul le responsable de l'agence (`MANAGER` ou `ADMIN`) doit pouvoir importer et annuler un import. | Fait pour les imports de contacts, sociétés, leads et dossiers et leur annulation : un agent reçoit 403 et ne voit pas les boutons. L'import d'annonces (SF-31) reste ouvert aux agents. | `@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")`, `GuidedImportBackendE2ETest.ca12_*` |

### 4.6 Accès

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-CRM-030 | Une agence ne doit jamais lire ni relier les lignes d'une autre : chaque table du CRM porte `org_id`, le filtre `orgIdFilter` et des clés étrangères composées `(org_id, id)`. | Fait | V225 à V237, `CampaignsAndCompaniesBackendE2ETest`, balayage d'isolation (`UnfilteredEntities`) |
| EX-CRM-031 | Quand l'agence restreint ses agents à « mes dossiers », un agent ne doit voir que les leads, contacts, opportunités, clients, comptes, consentements et honoraires de ses dossiers. | Fait | `security/DossierScope.java`, `security/DealScope.java`, `DossierScopeGuard.LINKED`, `DossierScopeBackendE2ETest` |
| EX-CRM-032 | Un contact confidentiel ne doit être lisible que par son auteur, les managers et l'administrateur ; son nom ne doit jamais être copié vers le dossier, les parties ou le client, ni sortir par les exports, l'API publique, l'assistant ou MCP. | Fait | `AccessPolicy.canSeeContact`, `contact.confidential`, `EntrustedPropertyBackendE2ETest` |
| EX-CRM-033 | Les objets partagés entre organisations (bien, bourse, mandat) ne doivent être lus que par leur service dédié, qui vérifie le mandat, la saisie ou la propriété. | Fait | `OrgScope.as` / `OrgScope.unfiltered`, `MandateMarketplaceService`, `EntrustedPropertyService` |

### 4.7 Consentement, messages, facture et espace client

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-CRM-034 | Le consentement doit suivre la personne : celui donné dans un dossier vaut dans ses autres dossiers, le plus récent l'emporte, et un accord ou un refus peut se noter sur la fiche contact sans dossier. | Fait | V226, V233, `ConsentementRepository` (`findByDossierId…`), `POST /api/v1/consentements` (`contactId`), `GET ?contactId=` |
| EX-CRM-035 | Un lead peut exister sans contact (le contact naît à la conversion) : un consentement doit donc pouvoir être enregistré sur le contact ou sur le lead, l'un des deux étant obligatoire (ADR 0015, décision D2). | Fait. Le dossier reste admis seul : le mandat d'un propriétaire anonyme n'a ni contact ni lead. | V246 (`ck_consentement_owner`), `PersonLinksBackendE2ETest` |
| EX-CRM-036 | Un message (WhatsApp, e-mail, SMS) doit être relié aussi au contact (`contact_id`), en gardant son lien au dossier, pour le retrouver sur la fiche de la personne quel que soit le dossier (décision D3). | Fait | V246 (`message.contact_id`, rempli pour les messages existants), `DossierPersonListener` (nouveaux messages), `DealConversionService.linkMessages` (conversion, choix d'une personne connue), `PersonLinksBackendE2ETest` |
| EX-CRM-037 | La facture d'honoraires doit être portée par le compte (un compte de gestion se facture au mois sans dossier) ; l'espace client doit s'ouvrir par le contact et montrer ses dossiers en cours et ses comptes, un cotitulaire pouvant être coupé sans l'autre. | Fait | V226, V233, V235 (`account_id`, `fee_period`), V227, V229 (`client_auth_token.contact_id`), `GET|POST /api/v1/accounts/{id}/fee-requests` |

### 4.8 Écrans

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-CRM-038 | Les écrans du § 9 doivent permettre à l'agent de suivre ses dossiers (liste et colonnes par étape), de travailler un dossier, de voir ses leads, opportunités, contacts, clients et sociétés, et ses campagnes. | Fait | `frontend/src/app/app.routes.ts`, `pages/dossiers/`, `pages/contacts/`, `pages/clients/`, `pages/campaigns/`, parcours `01`, `23`, `37`, `39` |

### UC-CRM1 — Une demande arrive et devient une affaire

- **Déclencheur :** une demande du portail, de l'API publique, d'un import, ou saisie par l'agent.
- **Préconditions :** l'agence existe ; l'agent a le rôle `AGENT` ou plus.
- **Scénario nominal :** 1. Atlas crée le dossier du type choisi (achat, location, générique, démo B2B) à l'état initial de son workflow, avec son lead. 2. Le dossier est attribué selon le mode de l'agence (file commune, agent de l'annonce, tour de rôle). 3. L'agent appelle ; un appel « Joint » passe le dossier en qualification. 4. L'agent passe le dossier en Qualifié : le contact et l'opportunité sont créés. 5. Si la personne est déjà connue, Atlas la propose ; l'agent choisit. 6. L'agent planifie des visites, puis conclut par le formulaire de vente : le compte s'ouvre et le client est créé.
- **Variantes et erreurs :** perte : raison du référentiel proposée ; démo B2B : raison exigée. Passage soumis à accord : la demande attend un manager, le formulaire de vente répond 202. Raison inconnue : « raison de perte inconnue pour ce type de dossier ».
- **Exigences :** EX-CRM-001 à 005, 014 à 022.

### UC-CRM2 — Un propriétaire confie son bien

- **Déclencheur :** un mandat signé dans la bourse (SF-06), ou un bien confié de vive voix ou sur papier.
- **Scénario nominal :** 1. Le dossier de mandat s'ouvre avec le contact du propriétaire (ou sans nom s'il est anonyme). 2. À la signature, l'opportunité mandat et le compte de vente ou de gestion s'ouvrent. 3. L'agence commercialise : annonce, visites, offre, compromis, gagné.
- **Exigences :** EX-CRM-023 à 026.

### UC-CRM3 — Le responsable importe les fichiers de l'agence

- **Déclencheur :** le responsable ouvre l'import guidé depuis Contacts, ou un des boutons Sociétés, Leads ou Dossiers.
- **Préconditions :** rôle `MANAGER` ou `ADMIN` (D7).
- **Scénario nominal :** 1. Il choisit ce qu'il importe : contacts seuls, contacts avec leur société, et s'il faut créer un dossier par ligne. 2. Il dépose le fichier (le modèle est proposé, tout fichier est accepté) ; Atlas reconnaît les colonnes, il les corrige. 3. L'aperçu montre les erreurs à corriger sur place et les doublons (même téléphone ou même e-mail) ; pour chaque doublon, il décide. 4. Il laisse le consentement « à recueillir » ou le déclare pour tout le fichier, avec son origine. 5. Il importe ; les lignes restées en erreur reviennent dans un fichier d'erreurs. 6. Pendant 14 jours, il peut annuler tout l'import en un clic.
- **Exigences :** EX-CRM-027 à 029, 039 à 046.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-CRM-01 | Le statut vit sur le dossier seul ; tout passage se fait par un code de statut validé par le workflow du type. | `DossierService`, `WorkflowValidationService` |
| R-CRM-02 | La conversion en contact et opportunité se fait à la sortie de « Nouveau » et « En qualification », dans le même dossier ; un dossier n'a qu'une opportunité (`uk_dossier_opportunity`). | `DealConversionService`, V225 |
| R-CRM-03 | Le compte s'ouvre à la conclusion (gagné, ou mandat signé), jamais avant ; une perte clôt les comptes ouverts. | `DealConversionService.accountKind`, `closeAccounts` |
| R-CRM-04 | Atlas ne fusionne jamais deux personnes seul : il propose, l'agent choisit. | `PUT /dossiers/{id}/deal/contact` |
| R-CRM-05 | Le rôle d'une personne dans une affaire est écrit une fois, dans `partie_prenante`, avec ses dates ; changer ou retirer un rôle ferme l'ancienne ligne. | V232, V236, `DealConversionService.roleChanged` |
| R-CRM-06 | Le nom, le téléphone et l'e-mail ne sont jamais copiés à côté d'un `dossier_id` ; ils sont lus sur le contact. Corrigés sur la fiche du contact ou sur le dossier, ils changent des deux côtés. | V231, V236, `DossierIdentity`, `ContactIdentityListener` |
| R-CRM-07 | Un contact confidentiel n'est vu que par son auteur, les managers et l'administrateur, et n'est jamais inscrit à une campagne. | `AccessPolicy.canSeeContact`, `CampaignService` |
| R-CRM-08 | Le bien n'appartient à aucune agence ; une agence ne le lit que par son mandat ou parce qu'elle l'a saisi. | `EntrustedPropertyService`, ADR 0005 |
| R-CRM-09 | « Supprimer » un dossier l'archive ; c'est refusé s'il porte une demande d'honoraires, un mandat, un parrainage, une réservation de lot (`DOSSIER_HAS_PROOFS`) ou un rendez-vous à venir (`DOSSIER_HAS_APPOINTMENTS`). | `security/DossierArchive`, V237 |
| R-CRM-10 | Les chiffres d'une campagne se comptent sur les dossiers visibles, jamais stockés ; l'envoi de messages exige un consentement MARKETING confirmé, un modèle approuvé, une fois par jour, 500 contacts au plus ; chaque envoi laisse une ligne d'historique (`campaign_send`, V268). L'état d'une campagne (en cours, à venir, terminée) se lit de ses dates. Le budget, l'objectif chiffré et le coût par lead ne sont envoyés qu'aux managers et à l'administrateur. Le nombre de campagnes en cours ou à venir est borné par le niveau (SF-08). | `CampaignService`, `CampaignMessageService` |

## 6. Modèle de données

### 6.1 Objets

```mermaid
erDiagram
    CAMPAIGN ||--o{ LEAD : "origine (facultative)"
    CAMPAIGN }o--o{ CONTACT : campaign_contact
    LEAD }o--o| CONTACT : "contact_id"
    DOSSIER ||--|| LEAD : "lead_id"
    DOSSIER |o--o| OPPORTUNITY : "opportunity_id"
    CONTACT }o--o{ OPPORTUNITY : contact_opportunity
    CONTACT }o--o| SOCIETE : "societe_id"
    CUSTOMER }o--o{ CONTACT : "customer_contact (rôle)"
    CUSTOMER ||--o{ ACCOUNT : ""
    OPPORTUNITY ||--o{ ACCOUNT : ""
    OPPORTUNITY }o--o| BIEN : "property_id"
    BIEN ||--o{ BIEN_PROPRIETAIRE : "parts"
    DOSSIER ||--o{ PARTIE_PRENANTE : "rôles datés"
```

| Objet | Table | Migration | Ce qu'il dit |
|---|---|---|---|
| Campagne | `campaign`, `campaign_contact`, `campaign_send` | V225, V267, V268 | D'où vient le lead ; quels contacts on vise ; canal, objectif, budget ; relances envoyées |
| Lead | `lead` | V225 | Qui s'est manifesté et pour quoi ; garde la demande telle qu'elle est arrivée |
| Contact | `contact` | V225 | Qui est la personne (nom, téléphone, e-mail, adresse, confidentiel) |
| Société | `societe` | V225 | Raison sociale, ICE, RC |
| Opportunité | `opportunity`, `contact_opportunity` | V225, V228, V239 | L'affaire : type (achat, location, mandat, B2B), origine du mandat, bien, prix final, date |
| Client | `customer`, `customer_contact` | V225 | Avec qui l'agence est en relation après la conclusion |
| Compte | `account` | V225, V235 | Ce que l'agence gère : type, état, dates, motif de clôture ; contrat de gestion |
| Bien | `property`, `bien_proprietaire` | V228 | Le logement ou terrain, ses propriétaires et leurs parts |
| Dossier | `dossier`, `partie_prenante` | V225, V230 à V237 | Où se fait le travail : type, statut, workflow, agent ; rôles datés |

### 6.2 Types de dossier et workflows système

| Type | Libellé | États (ordre du workflow système) |
|---|---|---|
| `CRM_LEAD` | Générique | Nouveau, En qualification, Qualifié, Visite planifiée, Gagné, Perdu |
| `CRM_LEAD_BUY` | Achat | Comme `CRM_LEAD` |
| `CRM_LEAD_RENT` | Location | Comme `CRM_LEAD` |
| `CRM_MANDATE_SALE`, `CRM_MANDATE_RENT` | Mandat de vente, de location | Mandat à signer, Mandat signé, En vente, Visite planifiée, Visite faite, Offre reçue, Négociation, Compromis signé, Gagné, Perdu |
| `CRM_LEAD_B2B_DEMO` | Démo B2B | Nouvelle demande, Qualifiée, Démo planifiée, Démo réalisée, Gagnée, Perdue (retours en arrière réservés aux managers) |

Une agence peut publier son propre workflow pour un type (`workflow_definition`) ; il remplace alors le modèle système.

### 6.3 Cycle de vie du compte

```mermaid
stateDiagram-v2
    [*] --> Ouvert : affaire gagnée ou mandat signé
    Ouvert --> Actif
    Ouvert --> Clos
    Actif --> Suspendu : litige ou impayé
    Actif --> Clos
    Suspendu --> Actif
    Suspendu --> Clos
    Clos --> [*]
```

Le client n'a pas d'état enregistré : il est actif s'il a au moins un compte non clos.

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT | OWNER | Visiteur |
|---|---|---|---|---|---|
| Créer, suivre, changer le statut d'un dossier | Oui | Oui | Oui (les siens si « mes dossiers ») | Non | Non |
| Prendre un dossier non attribué | Oui | Oui | Oui | Non | Non |
| Réattribuer, réattribuer en masse | Oui | Oui | Non | Non | Non |
| Valider un passage soumis à accord | Oui | Oui | Non | Non | Non |
| Archiver, restaurer un dossier | Oui | Non | Non | Non | Non |
| Voir un contact confidentiel | Oui | Oui | Son auteur seulement | Non | Non |
| Créer une campagne, envoyer ses messages | Oui | Oui | Non | Non | Non |
| Inscrire un contact à une campagne | Oui | Oui | Oui (contacts qu'il voit) | Non | Non |
| Importer (contacts, sociétés, leads, dossiers) ; annuler un import | Oui | Oui | Non | Non | Non |
| Publier un workflow d'agence | Oui | Non | Non | Non | Non |

## 8. API

| Méthode | Route | Rôle | Réponses |
|---|---|---|---|
| `POST`, `GET` | `/api/v1/dossiers`, `/api/v1/dossiers/{id}` | ADMIN, PRO | 200, 404 hors de « mes dossiers » |
| `GET` | `/api/v1/dossiers/{id}/transitions` | ADMIN, PRO | Passages permis, raisons de perte, accord requis |
| `PATCH` | `/api/v1/dossiers/{id}/status` | ADMIN, PRO | 400 passage refusé ou raison inconnue |
| `POST` | `/api/v1/dossiers/{id}/claim`, `/assign`, `/bulk-reassign` | `claim` : ADMIN, PRO, MANAGER ; les autres : ADMIN, MANAGER | 200, 403 |
| `POST` | `/api/v1/dossiers/{id}/archive`, `/restore` ; `GET /archived` | ADMIN | 409 `DOSSIER_HAS_PROOFS`, `DOSSIER_HAS_APPOINTMENTS` |
| `GET`, `POST` | `/api/v1/dossiers/{id}/sale` | ADMIN, PRO | 202 quand un manager doit valider |
| `GET`, `PUT` | `/api/v1/dossiers/{id}/deal`, `/deal/contact`, `/deal/campaign` | ADMIN, PRO | 409 campagne sur un mandat |
| `GET`, `PATCH` | `/api/v1/contacts`, `/api/v1/contacts/{id}` ; `PUT /contacts/{id}/company` | ADMIN, PRO | 404 contact confidentiel non visible |
| `GET` | `/api/v1/leads`, `/api/v1/opportunities?kind=&state=`, `/api/v1/customers` | ADMIN, PRO | Pages |
| `POST` | `/api/v1/accounts/{id}/status` | ADMIN, PRO | 400 passage non permis |
| `GET`, `POST`, `PUT` | `/api/v1/companies[/{id}]` | ADMIN, PRO | 409 ICE déjà utilisé |
| `GET`, `POST`, `PUT` | `/api/v1/campaigns[/{id}]`, `/contacts/{contactId}`, `/messages[/audience]` | ADMIN, PRO (création et messages : managers) | 403, 409 audience changée |
| `GET`, `PUT`, `POST`, `DELETE` | `/api/v1/annonces/{id}/entrustment[/owners/{ownerId}]` | ADMIN, PRO | Bien confié, propriétaires et parts |
| `POST` | `/api/v1/contacts/import/preview`, `/simulate`, `/api/v1/contacts/import` | ADMIN, MANAGER | Aperçu, simulation, bilan ; `rowModes`, `corrections`, `consentOrigin`, `consentChannels`, `consentType` |
| `POST` | `/api/v1/companies/import/preview`, `/simulate`, `/api/v1/companies/import` | ADMIN, MANAGER | Idem, sans accord |
| `POST` | `/api/v1/leads/import/preview`, `/simulate`, `/api/v1/leads/import` | ADMIN, MANAGER | Idem ; `caseType` pour un import de dossiers |
| `GET` | `/api/v1/leads/import/history[/{id}]` | ADMIN, PRO | Historique des imports |
| `GET`, `POST` | `/api/v1/imports`, `/api/v1/imports/{id}/cancel` | ADMIN, MANAGER | Imports des 14 derniers jours ; 409 après 14 jours ou déjà annulé, 404 hors agence |

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/dossiers` | Dossiers | Liste et colonnes par étape, chaque colonne chargée à part ; une carte posée dans Gagné ou Perdu ouvre le dossier pour conclure ; bouton « Archivés » (admin) |
| `/pro/dossiers/:id` | Fiche dossier | En-tête (nom, appel, ligne des étapes, boutons de passage) et cinq onglets : Suivi, Rendez-vous, Compromis, Client, Activité ; carte de l'affaire (personne, campagne, comptes) |
| `/pro/contacts` | Contacts | Onglets Leads, Opportunités, Contacts, Clients, Sociétés ; bouton « Importer » |
| `/pro/contacts/:id` | Fiche contact | Coordonnées, société, dossiers, clients et comptes, rôles passés, consentements |
| `/pro/societes/:id` | Fiche société | Raison sociale, ICE, RC, contacts |
| `/pro/clients` | Clients et comptes | Les clients nés d'une affaire gagnée ou d'un mandat signé, et leurs comptes |
| `/pro/campagnes` | Campagnes | Chiffres clés, recherche, filtres par état (en cours, à venir, terminées) et par canal ; pour un manager, l'objectif de chaque campagne et la note de limite du niveau |
| `/pro/campagnes/canaux` | Bilan par canal | Leads, qualifiés, gagnés et part des leads gagnés par canal ; à retenir ; coût par lead pour un manager |
| `/pro/campagnes/nouvelle` | Nouvelle campagne (managers) | Trois étapes : campagne (nom, canal, objectif), période et budget, contacts à inscrire ; récapitulatif ; `?copie=ID` reprend une campagne existante |
| `/pro/campagnes/:id` | Fiche campagne | Onglets Vue d'ensemble (leads par étape, objectif et budget, par agent, dernière relance), Leads, Contacts inscrits (part des accords confirmés), puis Relance et Réglages pour un manager |
| `/pro/relances` | Relances et visites | La liste du jour : nouveaux clients sans contact, tâches dues, réponses, clients silencieux depuis 3 jours, rendez-vous des 7 jours |
| `/pro/workflow-admin` | Règles des dossiers | Étapes et automatisations par type (admin) |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Message de campagne | Contacts inscrits | WhatsApp (modèle `client_follow_up`) | MARKETING confirmé |
| Nouveau lead attribué | Agent | In-app | Non |
| Passage à valider | Managers | In-app (badge) | Non |
| `dossier.created`, `dossier.status_changed` | Abonnements webhook de l'agence | Webhook (ids seulement, jamais nom ni téléphone) | Non |

## 11. Conformité et sécurité

Données personnelles : nom, téléphone, e-mail, adresse du contact ; ICE et RC de la société. Elles ne sont stockées qu'une fois, sur le contact (R-CRM-06). Le consentement (loi 09-08) suit la personne et garde le lead où il a été donné. Les contacts confidentiels ne sortent pas de l'agence par les exports, l'API, l'assistant ou MCP. L'isolation entre agences est garantie par la base (clés composées) et pas seulement par le code.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-CRM-01 | EX-CRM-020, 022 | Étant donné un dossier d'achat nouveau, quand l'agent le passe en Qualifié puis en Gagné par le formulaire de vente, alors un contact, une opportunité, un client et un compte achat existent, et le dossier garde le même id. | `DealConversionBackendE2ETest`, parcours `01-agent-lead-gagne` |
| CA-CRM-02 | EX-CRM-021 | Étant donné un contact connu avec le même téléphone, quand un nouveau dossier est qualifié, alors la personne est proposée et rien n'est fusionné tant que l'agent ne choisit pas. | `DealConversionBackendE2ETest` |
| CA-CRM-03 | EX-CRM-028 | Étant donné un fichier avec une ligne déjà connue, quand l'agent importe, alors la ligne est ignorée et aucun dossier n'est créé. | `ContactImportBackendE2ETest` |
| CA-CRM-04 | EX-CRM-031 | Étant donné « mes dossiers » activé, quand un agent ouvre le contact d'un dossier d'un autre agent, alors il reçoit 404. | `DossierScopeBackendE2ETest` |
| CA-CRM-05 | EX-CRM-032 | Étant donné un contact confidentiel, quand un autre agent liste les contacts, alors il ne le voit pas. | `EntrustedPropertyBackendE2ETest` |
| CA-CRM-06 | EX-CRM-012 | Étant donné une campagne, quand un agent y inscrit un contact confidentiel, alors c'est refusé. | À écrire (règle dans `CampaignService`, sans test dédié trouvé) |
| CA-CRM-07 | EX-CRM-007 | Étant donné un rôle changé, alors l'ancienne ligne de `partie_prenante` est fermée et apparaît dans les rôles passés de la fiche contact. | `PartyRoleHistoryBackendE2ETest` |
| CA-CRM-08 | EX-CRM-026 | Étant donné une annonce, quand on la relie à un mandat qui n'existe pas, alors la base refuse ; un lien vide reste admis. | `PersonLinksBackendE2ETest` |
| CA-CRM-09 | EX-CRM-036 | Étant donné un message écrit avant la qualification, quand le dossier est qualifié, alors le message est relié au contact ; s'il change de personne, il la suit. | `PersonLinksBackendE2ETest` |
| CA-CRM-10 | EX-CRM-041 | Étant donné un fichier dont une ligne a le téléphone d'un contact existant, quand l'aperçu s'affiche, alors la ligne est marquée comme doublon et l'agent choisit quoi en faire. | `GuidedImportBackendE2ETest.ca041_*`, `listing-import-dialog.component.spec.ts` |
| CA-CRM-11 | EX-CRM-045 | Étant donné un import fait il y a moins de 14 jours, quand le responsable l'annule, alors ce qu'il a créé est archivé (en attendant la corbeille) ; après 14 jours, l'annulation est refusée. | `GuidedImportBackendE2ETest.ca11_*`, `recent-imports-dialog.component.spec.ts` |
| CA-CRM-12 | EX-CRM-046 | Étant donné un agent sans rôle de manager, quand il ouvre l'import, alors il est refusé (403). | `GuidedImportBackendE2ETest.ca12_*` |

## 13. Indicateurs

- Part des dossiers qualifiés dont la personne a été choisie parmi les propositions (doublons évités).
- Part des leads avec une campagne d'origine.
- Nombre de comptes ouverts et clos par mois, par type.
- Lignes ignorées et avertissements par import de contacts.

## 14. Décisions et questions ouvertes

Adel a tranché les huit questions de la première version le 2026-12-27. Les exigences concernées décrivent désormais la cible ; leur état dit où en est le code. L'import guidé, codé le 2026-12-28, a posé trois questions (Q1 à Q3), tranchées par Adel le même jour. Aucune question ouverte.

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D1 | Clés étrangères du mandat vers le bien et de l'annonce vers le mandat | Ajouter les deux clés ; les liens restent facultatifs (EX-CRM-026) | 2026-12-27 | Adel |
| D2 | Consentement avant contact | Garder l'ADR : un lead peut exister sans contact, le consentement va sur le contact ou sur le lead (EX-CRM-035) | 2026-12-27 | Adel |
| D3 | Messages et personne | Relier aussi chaque message au contact, en gardant le dossier (EX-CRM-036) | 2026-12-27 | Adel |
| D4 | Total des quote-parts à 100 % | Le vérifier dans la base, et garder le contrôle de l'écran (EX-CRM-024) | 2026-12-27 | Adel |
| D5 | Moment de la conversion | Garder le comportement actuel : tout statut au-delà de « En qualification » convertit (EX-CRM-020) | 2026-12-27 | Adel |
| D6 | Critères, notes et score | Ils restent sur le dossier ; le lead les atteint par son dossier (EX-CRM-001) | 2026-12-27 | Adel |
| D7 | Import | Concevoir un import guidé : choix de ce qu'on importe, boutons Sociétés, Leads et Dossiers, doublons décidés par l'agent, consentement « à recueillir » ou déclaré pour le fichier, modèle et correspondance automatique des colonnes, erreurs corrigées ou renvoyées en fichier, annulation en un clic pendant 14 jours, responsable seulement (EX-CRM-039 à 046) | 2026-12-27 | Adel |
| D8 | Archivage d'un contact | Ajouter le bouton « Archiver » sur la fiche contact, avec « Désarchiver » (EX-CRM-013) | 2026-12-27 | Adel |

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| Q1 | Qui annule un import ? D7 dit le responsable ; SF-31 EX-QDD-006 disait l'administrateur seul. | Le responsable et l'administrateur (`MANAGER`, `ADMIN`), comme pour lancer l'import ; SF-31 est aligné | 2026-12-28 | Adel |
| Q2 | Sans corbeille (SF-31, lot 2), que devient ce qu'un import annulé a créé ? | Archivé dès maintenant (contacts, dossiers), ce qui se défait ; une société créée que plus rien n'utilise est effacée. L'annulation passera à la corbeille avec le lot 2 de SF-31 | 2026-12-28 | Adel |
| Q3 | Que crée le bouton « Importer » de la page Dossiers, à côté de « Importer des leads » ? | Des dossiers d'un type choisi : acquéreur, locataire, mandat de vente ou de location ; « Importer des leads » garde le type par défaut | 2026-12-28 | Adel |

Note de migration, relevée le 2026-12-27 : V236 et V237 ajoutent des clés étrangères sur des lignes existantes sans retirer d'abord les orphelines, et V236 supprime des lignes de `contact_opportunity` sans retour possible. Les clés de D1 auront le même risque. Une répétition sur une copie de la préproduction est conseillée avant de passer ces migrations à la main (ADR 0007).
