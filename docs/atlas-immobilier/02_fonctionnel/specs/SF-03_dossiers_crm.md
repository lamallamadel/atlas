# SF-03 Dossiers et CRM : une personne, une affaire, un compte, et un dossier où se fait le travail

> **Type** : AS-IS + TO-BE  
> **Statut** : Brouillon. Décrit le modèle défini par Adel (ADR 0015) et le code ; ne le redessine pas. Décisions d'Adel du 2026-12-27 au § 14 : elles fixent la cible, l'état dit où en est le code. Expérience par type (§ 4.9) : décisions d'Adel du 2026-12-31 au § 14 (D9 à D14).  
> **Source de vérité** : Oui (objets du CRM et leurs liens, cycle de vie du dossier, conversion, rôles, campagnes, imports de leads et de contacts, droits d'accès, consentement rattaché à la personne, écrans CRM)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-28, sur `master` au commit `09620a1` et la branche de l'import guidé (lecture du code, tests E2E H2) ; § 4.9 et § 6.2 relus le 2026-12-31 sur `master` au commit `ebb33b1` (lecture du code) ; pièces attendues (EX-CRM-058 à 063, R-CRM-14 à 16) relues le 2026-12-31 sur la branche du lot 6 (lecture du code, tests E2E H2, Vitest, parcours 50)  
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

Expérience par type (cible, décisions D9 à D13 du 2026-12-31) : la liste, le tableau et la fiche doivent montrer ce qui compte pour un acquéreur, un locataire, un vendeur ou un bailleur, sans changer la structure commune. Onze exigences s'ajoutent (EX-CRM-047 à 057, § 4.9), sans nouvelle donnée à enregistrer : **11 faites (lots 1 à 5, codés le 2026-12-31), 0 partielle, 0 manquante** : le palier décidé (D9) est codé. Total : sur 57 exigences, 56 faites, 0 partielle, 1 manquante (EX-CRM-029).

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent | `AGENT` (`PRO`) | Crée et suit ses dossiers, change leur statut, ajoute des personnes, choisit une personne proposée, importe des contacts, inscrit des contacts à une campagne |
| Manager | `MANAGER` | Tout ce que fait l'agent, plus : réattribuer, valider les passages soumis à accord, créer les campagnes et leur envoyer des messages, voir les contacts confidentiels |
| Administrateur d'agence | `ADMIN` | Tout ce qui précède, plus : archiver et restaurer un dossier, régler « mes dossiers », publier les workflows de l'agence |
| Propriétaire | `OWNER` | Confie un bien par la bourse (SF-06) ; n'entre jamais dans le CRM de l'agence |
| Client final | aucun | Ouvre son espace client par un lien rattaché à son contact |

## 3. Périmètre

**Inclus :** les objets lead, contact, société, campagne, opportunité, client, compte, bien et dossier, et leurs liens ; les types et statuts de dossier, le workflow, la conversion ; les rôles d'une personne dans une affaire ; le mandat vu comme opportunité ; les campagnes ; l'import CSV de leads, l'import de contacts seuls et l'import guidé qui doit les remplacer ; l'isolation entre agences, « mes dossiers », les contacts confidentiels ; le consentement rattaché à la personne ; les écrans Dossiers, Contacts, Clients et comptes, Campagnes, Relances ; ce que la liste, le tableau et la fiche d'un dossier montrent selon son type (§ 4.9).

**Exclu :** le pipeline des démos B2B en détail (SF-04) ; la bourse aux mandats et la signature (SF-06, SF-07) ; les honoraires et la comptabilité (SF-25) ; l'import Google Contacts et Outlook (SF-18) ; les doublons, la simulation d'import, la fusion et la corbeille (SF-31) ; la gestion locative au-delà du contrat de gestion (V1.5, hors ADR 0015) ; les fonctions IA du dossier (SF-10) ; les pièces attendues par type, le financement de l'acquéreur, la solvabilité du locataire, l'estimation du bien et un workflow propre au mandat de location (après le lancement, § 4.9).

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

### 4.9 Expérience par type (cible, décisions D9 à D14 du 2026-12-31)

Tous les dossiers gardent la même structure : en-tête, ligne des étapes, onglets. Ce qui change selon le type, c'est ce que l'écran met en avant. Le type se lit par un repère (une tuile avec une icône, marine pour qui cherche un bien, cuivre pour qui en confie un) toujours accompagné de son libellé. Aucune couleur n'est ajoutée au design system : les couleurs restent réservées aux états.

| Type | Libellé | Rôle affiché | Famille | Chiffre clé | Cartes propres au type (onglet Suivi) | Colonne de droite | Nom de l'onglet documents |
|---|---|---|---|---|---|---|---|
| `CRM_LEAD_BUY` | Achat | Acquéreur | Cherche un bien | Budget maximum | Son projet | Biens de l'agence qui correspondent à son projet | Compromis et documents |
| `CRM_LEAD_RENT` | Location | Locataire | Cherche un bien | Loyer maximum, par mois | Son projet | Biens à louer qui correspondent à son projet | Bail et documents |
| `CRM_MANDATE_SALE` | Mandat de vente | Vendeur | Confie un bien | Prix affiché | Bien confié, Mandat, Diffusion | Acquéreurs de l'agence pour ce bien | Mandat et documents |
| `CRM_MANDATE_RENT` | Mandat de location | Bailleur | Confie un bien | Loyer demandé, par mois | Bien confié, Mandat, Diffusion | Locataires de l'agence pour ce bien | Mandat et documents |
| `CRM_LEAD` | Prospect | Client | Neutre | Aucun | Projet à préciser | Rien tant que le projet n'est pas précisé | Compromis et documents |
| `CRM_LEAD_B2B_DEMO` | Démo B2B | Agence | Neutre | Aucun | Sa demande | Aucune | Documents |

Les demandes de démo gardent leur écran (`/pro/b2b-demo`, SF-04) et n'entrent pas dans le filtre par type de la liste. Le rôle affiché décrit le type du dossier ; les rôles des personnes d'une affaire (EX-CRM-007) ne changent pas.

Les exigences sont livrées par lots, dans cet ordre. Chaque lot se livre seul. Les lots 1 à 5 forment le palier décidé avant le lancement (D9) ; le lot 6 ouvre les sujets qui enregistrent de nouvelles données (D14).

| Lot | Contenu | Exigences | Serveur | Migration |
|---|---|---|---|---|
| 1 (codé le 2026-12-31) | Référentiel de type et repère visuel ; un seul jeu de libellés d'étapes | EX-CRM-047, 048 | Aucun changement | Aucune |
| 2 (codé le 2026-12-31) | Liste : filtre par type, compteurs, étapes du type | EX-CRM-049, 050 | Paramètre `statusCode`, compteurs par type, étapes ordonnées du type | Aucune ; l'index reste à poser si la mesure le demande |
| 3 (codé le 2026-12-31) | Liste et aperçu : colonnes selon le type | EX-CRM-051 | Résumé par lot de dossiers (`GET /api/v1/dossiers/summaries`) | Aucune |
| 4 (codé le 2026-12-31) | Tableau par type | EX-CRM-052 | Aucun changement au-delà du lot 2 | Aucune |
| 5 (codé le 2026-12-31) | Fiche : en-tête, onglet documents, cartes du mandat, prochaine action, projet à préciser | EX-CRM-053 à 057 | Changement de type d'un prospect (`POST /api/v1/dossiers/{id}/case-type`) ; lecture de la fiche de mandat (`GET /api/v1/dossiers/{id}/mandate-sheet`) | Aucune |
| 6 (codé le 2026-12-31) | Pièces attendues par type : liste, pièce reçue, carte de la fiche, dépôt, avancement dans l'aperçu, réglage de l'agence | EX-CRM-058 à 063 | Liste et état des pièces d'un dossier, mention « vue sur place », rattachement d'un document, avancement dans le résumé, règles de l'agence | V269 : `document.piece_code`, `dossier_piece_seen`, `dossier_piece_rule` |

| ID | Exigence | État | Preuve |
|---|---|---|---|
| EX-CRM-047 | Chaque type de dossier doit avoir, à un seul endroit de l'écran, son libellé, le rôle affiché, sa famille (cherche un bien, confie un bien, neutre), son repère et le nom de son onglet documents (tableau ci-dessus). Le repère et le libellé doivent s'afficher partout où un dossier est cité : lignes de la liste, cartes du tableau, aperçu, titre de la fiche. | Fait (lot 1, 2026-12-31). Un seul référentiel à l'écran donne à chaque type son libellé, son rôle, sa famille, son repère et le nom de son onglet documents. Le repère (primitive `ds-type-mark` : marine pour qui cherche un bien, cuivre pour qui confie un bien, neutre sinon) et le libellé s'affichent sur les lignes de la liste, les cartes du tableau, l'aperçu, la carte mobile et le titre de la fiche ; la fiche écrit aussi le rôle (« Bailleur », « Locataire »…). Un mandat de location ne se lit plus « Location », un prospect se lit « Prospect ». Les règles des dossiers, les campagnes, l'import d'annonce et la fiche contact lisent ce référentiel. Le nom de l'onglet documents est déclaré ici et branché au lot 5 (EX-CRM-054). Le rôle de la personne principale dans l'onglet « Personnes et accords » garde son propre vocabulaire. | `utils/dossier-types.ts`, `design-system/primitives/ds-type-mark`, `dossiers.component.ts`, `kanban-board.component.ts`, `mobile-dossier-card.component.ts`, `dossier-detail.component.ts`, `contact-detail.component.ts`, `workflow-rules.component.ts`, `campaign-view.ts`, `listing-import-dialog.component.ts` |
| EX-CRM-048 | Le libellé d'une étape doit être celui du référentiel de l'agence (`CASE_STATUS`), lu sur le serveur. La carte de statut, le journal d'activité, les filtres et le tableau doivent écrire le même mot pour la même étape. | Fait (lot 1, 2026-12-31). L'écran lit une fois le référentiel `CASE_STATUS` de l'agence (`GET /api/referentials`) et en fait le libellé du journal d'activité, des filtres et des colonnes du tableau ; la carte de statut le lisait déjà. Sans réponse du serveur, l'écran écrit les libellés que le serveur crée pour chaque agence : « En commercialisation », « Visite effectuée », « Rendez-vous ». La mention « (Legacy) » du référentiel n'est jamais affichée. La page d'aide est alignée, en français et en arabe. Reste hors de cette exigence : l'accueil et les rapports abrègent encore « RDV ». | `utils/dossier-stages.ts`, `services/stage-labels.service.ts`, `app-layout.component.ts`, `utils/activity-view.ts`, `dossiers.component.ts`, `kanban-board.component.ts`, `aide.content.ts` |
| EX-CRM-049 | La liste doit se filtrer par type (Achat, Location, Mandat de vente, Mandat de location, Prospect) et afficher le nombre de dossiers de chaque type, calculé par le serveur en une seule requête, sur les dossiers que l'utilisateur a le droit de voir. | Fait (lot 2, 2026-12-31). Au-dessus de la liste et du tableau, une puce par type (Achat, Location, Mandat de vente, Mandat de location, Prospect) avec son repère, le rôle au pluriel et le nombre de dossiers, et « Tous les types » avec le total. `GET /api/v1/dossiers/facets` compte tout en une requête groupée sur les dossiers que l'utilisateur voit (agence, « mes dossiers », archives exclues), avec les critères de la liste : recherche, agent, annonce, source. Un type choisi ne vide pas les compteurs des autres. Les demandes de démo ne sont pas proposées ; hors de l'équipe Atlas, les compter est refusé (403) comme les lister. Le type reste dans l'adresse (`?type=`) et se retrouve au retour d'un dossier. Un type sans dossier le dit : « Aucun dossier de type Mandat de location ». Le tableau ne montre que les dossiers du type choisi, dans les colonnes de ce type (EX-CRM-052). Si les compteurs ne répondent pas, la liste s'affiche sans eux. Reste hors de cette exigence : la fenêtre « Exporter » garde ses propres filtres et ne reprend pas le type choisi. | `DossierFacetService`, `DossierFacetsResponse`, `DossierController`, `DossierService`, `dossier-api.service.ts`, `utils/dossier-types.ts`, `dossiers.component.ts` |
| EX-CRM-050 | Quand un type est choisi, le filtre d'étape doit proposer les étapes de ce type, dans l'ordre du workflow publié par l'agence, sinon du modèle système (EX-CRM-014), et filtrer sur l'étape exacte. Sans type choisi, il garde les six états communs. | Fait (lot 2, 2026-12-31). Avec un type choisi, les puces d'étape sont celles que rend le serveur : les étapes du workflow publié par l'agence pour ce type, dans son ordre, sinon celles du modèle système, « Perdu » compris, chacune avec le libellé du référentiel de l'agence (à défaut le libellé système) et son nombre de dossiers. Une étape que le workflow ne connaît plus mais où un dossier se trouve encore suit les autres : aucun dossier ne reste hors d'atteinte. La puce filtre sur l'étape exacte (`statusCode` sur `GET /api/v1/dossiers`) : « Offre reçue » ne montre plus les mandats en négociation. Sans type, le filtre garde les six états communs (`status`), désormais avec leur nombre. Changer de type remet l'étape sur « Tous ». L'étape reste dans l'adresse (`?etape=`). | `DossierFacetService`, `DossierService.list`, `DossierStatusCodes`, `WorkflowValidationService`, `dossiers.component.ts` |
| EX-CRM-051 | Chaque ligne de la liste et l'aperçu doivent montrer ce qui compte pour le type : la recherche (acquéreur, locataire) ou le bien confié (mandat), le chiffre clé et la prochaine échéance. Ces données doivent être lues par lot pour la page affichée, sans alourdir la réponse de la liste. | Fait (lot 3, 2026-12-31). Après chaque page de la liste, l'écran lit en une demande le résumé de ses dossiers (`GET /api/v1/dossiers/summaries?ids=`, cent au plus) ; la réponse de la liste ne change pas. Pour un acquéreur ou un locataire : sa recherche (catégories, pièces ou chambres et surface minimum, quartiers et villes) et son budget ou loyer maximum, lus dans ses critères de recherche. Pour un vendeur ou un bailleur : le bien confié (l'annonce du dossier, sinon le bien de son mandat) et le prix affiché ou le loyer demandé. Un prospect n'a pas de chiffre clé. Pour tous : la prochaine action, soit le premier rendez-vous à venir ou la première tâche ouverte à échéance, sinon la plus ancienne tâche ouverte sans échéance ; une tâche dont l'échéance est passée est dite « En retard ». Sans rien de prévu : « Aucune action prévue », ou « Dossier clôturé ». Un dossier que l'utilisateur n'a pas le droit de voir (autre agence, « mes dossiers ») n'a pas de résumé. Le nombre de requêtes ne dépend pas du nombre de dossiers. À l'écran : avec un type choisi, les en-têtes parlent de ce type (« Acquéreur, Recherche, Budget », « Vendeur, Bien confié, Prix affiché ») et la ligne ne répète plus son libellé ; tous types mêlés, chaque montant dit ce qu'il mesure. L'étape est l'étape exacte, dans les mots de l'agence. La liste a une colonne par information à partir de 940 px de large, quatre colonnes et la prochaine action dessous à partir de 700 px, et trois lignes par dossier en dessous (cas de l'aperçu ouvert à 1280 px). L'aperçu met en avant le chiffre clé et la prochaine action ; sur téléphone, la carte dit la même chose en toutes lettres. Dans le tableau, chaque carte dit aussi la recherche ou le bien confié (deux lignes au plus), les secteurs ou le quartier, le chiffre clé et la prochaine action, en rouge et « En retard » quand son échéance est passée ; tous types mêlés, la carte dit son type et ce que mesure le montant ; avec un type choisi, elle ne les répète pas. Le tableau lit le résumé de ses cartes avec elles, une demande par centaine de cartes, et à nouveau après chaque dépôt et chaque « Voir plus ». Si le résumé ne répond pas, la ligne et la carte gardent leur contenu commun. Reste hors de cette exigence : les critères de recherche n'ont pas de devise, le budget s'affiche en dirhams. | `DossierSummaryService`, `DossierSummaryResponse`, `DossierController`, `dossier-api.service.ts`, `utils/dossier-summary.ts`, `utils/dossier-types.ts`, `dossiers.component.ts`, `mobile-dossier-card.component.ts`, `components/kanban-board.component.ts`, `design-system/patterns/kanban-column` |
| EX-CRM-052 | Quand un type est choisi, les colonnes du tableau doivent être les étapes du workflow de ce type. Déposer une carte doit suivre les mêmes règles que la fiche : passages permis, formulaire de vente, raison de perte, accord d'un manager (EX-CRM-017 à 019). Sans type choisi, le tableau garde les colonnes communes. | Fait (lot 4, 2026-12-31). Avec un type choisi, le tableau a une colonne par étape de ce type, dans l'ordre et avec les libellés que rend le serveur (`GET /api/v1/dossiers/facets`, comme le filtre de la liste) : dix colonnes pour un mandat de vente, de « Mandat à signer » à « Perdu ». Une étape que le workflow ne connaît plus mais où un dossier se trouve encore garde sa colonne. Chaque colonne charge ses dossiers par étape exacte (`statusCode`) et dit son nombre réel ; « Voir plus » charge la suite. Une ligne au-dessus du tableau dit ce que sont les colonnes. Sans type choisi, le tableau garde les six colonnes communes. Dans les deux cas, déposer une carte suit les règles de la fiche : l'écran lit les passages permis du dossier (`GET /api/v1/dossiers/{id}/transitions`) au moment du dépôt. Un passage que le workflow ne permet pas est refusé : la carte revient et un message dit les étapes possibles (« Passage non permis : de « Mandat à signer » vers « En commercialisation ». Étapes possibles : Mandat signé, Perdu. »). « Gagné » (formulaire de vente) et une perte avec raison ouvrent le dossier pour conclure, sur l'étape de clôture visée ; rien ne change avant la confirmation. Un passage soumis à accord laisse la carte à sa place et envoie la demande au manager. Un refus du serveur (rôle, condition) remet la carte et affiche son message. Une carte tenue près d'un bord fait défiler le tableau jusqu'aux étapes hors de vue. Si les étapes du type ne répondent pas, le tableau montre les six colonnes communes pour les dossiers du type. La carte du tableau dit la recherche ou le bien, le chiffre clé et la prochaine action, comme la ligne de la liste (EX-CRM-051). Reste hors de cette exigence : déposer une carte se fait à la souris, le passage au clavier se fait depuis la fiche. | `components/kanban-board.component.ts`, `design-system/patterns/kanban-column`, `pages/dossiers/dossiers.component.ts`, `components/dossier-status-card.component.ts`, `dossier-detail.component.ts`, parcours `49-kanban-par-type`, `46-kanban-colonne-pleine`, `13-admin-regles-dossiers` |
| EX-CRM-053 | L'en-tête de la fiche doit montrer le repère du type, le rôle affiché, le chiffre clé et un accès direct Appeler, WhatsApp et E-mail. | Fait (lot 5, 2026-12-31). L'en-tête de la fiche montre le repère du type, le rôle dans une pastille (« Vendeur », « Locataire »…), le chiffre clé du type à droite du titre (budget maximum, loyer maximum, prix affiché, loyer demandé, « par mois » pour un loyer) et trois liens directs : « Appeler » (ouvre aussi la fiche d'appel sous la conversation), « WhatsApp » et « E-mail ». Un lien n'apparaît que si le dossier a le numéro ou l'adresse ; un prospect n'a pas de chiffre clé. Pour un bien confié hors d'Atlas, le chiffre clé est le prix du bien confié. Une origine inconnue n'est plus écrite (« vient de Non renseignée »). Sur téléphone, le chiffre clé passe sous les liens. | `dossier-detail.component.{ts,html,css}` (`headRole`, `keyFigure`, `telHref`, `whatsAppHref`, `mailHref`), `dossier-detail.component.spec.ts`, parcours 23 et 06 |
| EX-CRM-054 | L'onglet documents doit porter le nom du type (tableau ci-dessus). Son identifiant technique ne doit pas changer : les liens existants continuent de l'ouvrir. | Fait (lot 5, 2026-12-31). L'onglet porte le nom du type : « Compromis et documents » (achat, prospect), « Bail et documents » (location), « Mandat et documents » (mandats). Son identifiant reste `documents` : les liens existants, les anciens noms d'onglet compris, l'ouvrent toujours. Le nom suit le type dès qu'un prospect est précisé. | `dossier-detail.component.ts` (`updateDocumentsTab`), `utils/dossier-types.ts` (`documentsTab`), `dossier-detail.component.spec.ts` (CA-CRM-19), parcours 23 et 06 |
| EX-CRM-055 | La fiche d'un mandat doit montrer le bien confié, le mandat (type, durée, échéance, honoraires, titre foncier), sa diffusion (annonces, visites, offres) et les clients de l'agence pour ce bien, lus sur le mandat lié, son suivi et l'appariement par annonce. Un mandat sans annonce doit le dire au lieu de laisser la carte vide. | Fait (lot 5, 2026-12-31). La fiche d'un mandat a trois cartes à gauche et une colonne de clients à droite, lues en une demande (`GET /api/v1/dossiers/{id}/mandate-sheet`, refusée par 409 pour un dossier qui n'est pas un mandat). « Bien confié » : titre, nature, surface, pièces, prix affiché ou loyer demandé, secteur, adresse. « Mandat » : type, durée, échéance, honoraires et qui les paie, titre foncier, état ; un mandat pas encore signé dit que l'échéance se fixe à la signature ; un bien confié sur papier ou par accord verbal dit son origine et que ses conditions ne sont pas enregistrées dans Atlas, sans rien inventer. « Diffusion » : les annonces de l'agence pour ce bien avec leur état et leur prix, le nombre de visites planifiées et d'offres reçues. À droite, « Acquéreurs pour ce bien » ou « Locataires pour ce bien » : l'appariement de l'annonce en ligne, avec ses actions (proposer, écarter, planifier la visite). Sans annonce en ligne, la carte dit de publier d'abord l'annonce et y mène si un brouillon existe ; sans bien ni annonce, chaque carte le dit. Règles tenues par le serveur : le bien se lit par le mandat signé, sinon par l'affaire du dossier s'il a été saisi par l'agence, sinon par l'annonce du dossier ; l'adresse et le titre foncier ne sortent que tant que le mandat signé sur Atlas est en cours (R-PROP-02) ; les visites comptées sont les rapprochements de ces annonces qui ont une visite planifiée, donc pour un agent borné à ses dossiers celles de ses seuls clients. Complété le 2026-12-31 : la liste et le tableau lisent aussi le bien d'un mandat conclu hors d'Atlas, tant que l'agence l'a saisi elle-même (R-CRM-08) ; le rapprochement suit le type du dossier dans les deux sens : un dossier d'achat ne se rapproche pas d'une location, un dossier de location ne se rapproche pas d'un bien à vendre, un prospect reste ouvert aux deux et ses critères tranchent. | `service/DossierMandateSheetService.java`, `DossierController`, `DossierMandateSheetBackendE2ETest` ; `service/DossierSummaryService.java` et `DossierSummariesBackendE2ETest` (bien confié hors Atlas) ; `DossierMatchingService.seeks`, `ReverseMatchingService`, `AnnonceBuyerMatchBackendE2ETest`, `DossierMatchingBackendE2ETest` ; `components/dossier-workspace/dossier-mandate.component.ts` (`app-dossier-mandate`, `app-dossier-mandate-clients`) et sa spec, `annonce-buyer-matches.component` (nom des clients selon le mandat), parcours 06 |
| EX-CRM-056 | La fiche doit avoir une seule carte « Prochaine action » : la prochaine échéance planifiée (rendez-vous ou tâche) d'abord, les suggestions ensuite, avec « C'est fait » et « Pas pertinent ». Elle remplace les cartes « Prochain rendez-vous » et « À faire maintenant » (décision D12). | Fait (lot 5, 2026-12-31). Une seule carte « Prochaine action » en tête de la colonne de gauche. D'abord la prochaine échéance planifiée du dossier (celle du résumé, EX-CRM-051) : son titre, sa date, « En retard » quand elle est passée, le lieu et les notes d'un rendez-vous ; « Marquer comme faite » pour une tâche, « Voir les rendez-vous » pour un rendez-vous. Sans rien de prévu, la carte le dit et propose « Nouvelle tâche » et « Nouveau rendez-vous » ; la tâche créée d'ici est rattachée au dossier et devient sa prochaine action. Un dossier clôturé le dit. Ensuite les suggestions, avec « C'est fait » et « Pas pertinent ». Les cartes « Prochain rendez-vous » et « À faire maintenant » sont retirées ; avec le module des suggestions arrêté, la carte reste, sans suggestions. | `components/next-actions/dossier-next-actions.component.ts` et sa spec, `task-form-dialog.component.ts` (`dossierId`), `dossier-detail.component.{ts,html}` (`loadSummary`, `completeNextTask`), parcours 23 |
| EX-CRM-057 | Un dossier Prospect doit pouvoir être précisé en Achat ou en Location depuis la fiche, sans changer d'étape (les trois types partagent le même workflow), avec une ligne dans l'historique. Tout autre changement de type doit être refusé : pour un bien confié, l'agent crée un dossier de mandat (décision D13). | Fait (lot 5, 2026-12-31). Sur la fiche d'un prospect ouvert, la carte « Projet à préciser » propose Achat ou Location ; le choix se confirme en deux temps parce que l'écran ne permet pas de revenir à Prospect. `POST /api/v1/dossiers/{id}/case-type` ne change que le type : l'étape, le numéro et l'agent restent. L'historique reçoit une ligne « Type du dossier » (« … a précisé le projet : dossier Location (était Prospect) »). L'affaire d'un prospect déjà qualifié, créée comme un achat, devient une location. Refus : type absent, inconnu ou de mandat (400) ; dossier qui n'est pas un prospect, dossier clôturé, ou étape absente des règles de l'agence pour le type visé (409) ; rejouer la même demande n'écrit rien de plus. Pour un bien confié, la carte renvoie vers la création d'un dossier de mandat. Complété le 2026-12-31 : les personnes inscrites comme acquéreurs d'un prospect précisé en Location en deviennent les locataires, l'ancien rôle restant daté dans l'historique ; l'inverse n'est pas fait, un achat pouvant porter le locataire en place. | `service/DossierCaseTypeService.java`, `DossierController`, `deals/DealConversionService.caseTypeChanged`, `ActivityType.CASE_TYPE_CHANGED`, `DossierCaseTypeChangeBackendE2ETest` ; `components/dossier-workspace/dossier-type-choice.component.ts` et sa spec, `utils/activity-view.ts`, parcours 23 |
| EX-CRM-058 | Chaque type de dossier doit avoir une liste de pièces attendues, dans un ordre fixe. Le modèle système (tableau « Pièces attendues, modèle système » ci-dessous) vaut pour toute agence qui n'a rien réglé. Un prospect et une demande de démo n'ont aucune pièce attendue. | Fait (lot 6, 2026-12-31). Le modèle système est dans le code ; chaque pièce a un code qui ne change pas et un libellé. `GET /api/v1/dossiers/{id}/pieces` rend la liste du type dans l'ordre, celle de l'agence si elle en a réglé une, sinon le modèle. Un prospect et une demande de démo rendent une liste vide. | `pieces/PieceCatalog.java`, `DossierPieceService`, `DossierPieceController`, `DossierPiecesBackendE2ETest` |
| EX-CRM-059 | Une pièce doit être reçue dans trois cas, et seulement eux : un document du dossier lui est rattaché ; l'agent la déclare « vue sur place », avec son nom et la date ; pour « Mandat signé », les deux parties ont fini de signer le mandat du dossier en ligne sur Atlas. Une signature sur papier déclarée par l'agence, ou le passage du dossier à « Mandat signé », ne suffit pas : le mandat papier se justifie par son scan ou par la mention « vue sur place ». Supprimer le document ou retirer la mention doit la rendre de nouveau attendue. La mention « vue sur place » et son retrait doivent laisser une ligne dans l'historique du dossier. | Fait (lot 6, 2026-12-31). L'état d'une pièce n'est jamais stocké : il se calcule à la lecture, depuis les documents du dossier rattachés à son code, la mention « vue sur place » et, pour « Mandat signé », la date à laquelle la signature en ligne du mandat s'est terminée (`mandate_document.completed_at`, et non `mandate.signed_at` que pose aussi une signature papier déclarée ; corrigé le 2027-01-01). Plusieurs documents peuvent justifier la même pièce. `PUT /api/v1/dossiers/{id}/pieces/{code}/seen` pose la mention (nom de l'agent, date) ; `DELETE` la retire. Rejouer l'une ou l'autre n'écrit rien de plus. L'historique reçoit « Pièce vue sur place » ou « Mention « vue sur place » retirée ». 400 pour une pièce que le type n'attend pas. | `DossierPieceService`, `DossierPieceSeenEntity`, `ActivityType.PIECE_SEEN_ON_SITE`, `PIECE_SEEN_REMOVED`, `DossierPiecesBackendE2ETest` ; `utils/activity-view.ts` |
| EX-CRM-060 | La fiche d'un dossier qui a des pièces attendues doit montrer une carte « Pièces » : son titre selon le type (« Pièces de l'acquéreur », « Pièces du locataire », « Pièces du bien »), l'avancement « N sur M », et pour chaque pièce son état, d'où vient sa réception et les actions permises (ajouter un fichier, vue sur place, retirer la mention). Les fichiers restent dans l'onglet documents du type. | Fait (lot 6, 2026-12-31). Carte dans la colonne du client de l'onglet Suivi, sous les cartes du mandat : titre du type, jauge « Pièces reçues : N sur M », et pour chaque pièce « Reçue » ou « Attendue », la preuve (nom du fichier, « Vue sur place par … le … », « Signé sur Atlas le … »), « Vue sur place » ou « Retirer la mention ». Le dépôt d'un fichier se fait dans l'onglet documents, où l'on choisit la pièce ; la carte le dit. Sur téléphone, la carte est sous la pastille du client (« Acquéreur », « Locataire », « Vendeur », « Bailleur »). Sans pièce attendue, la carte ne s'affiche pas. Une agence en lecture seule voit la carte, ses boutons sont inactifs. | `components/dossier-workspace/dossier-pieces.component.ts` et sa spec, `services/dossier-piece-api.service.ts`, `utils/dossier-types.ts` (`piecesTitle`), `dossier-detail.component.html`, parcours 50 |
| EX-CRM-061 | Le dépôt d'un document doit proposer la pièce à laquelle le rattacher, parmi celles du type. La liste des documents doit dire à quelle pièce un document est rattaché et permettre de le rattacher ou de le détacher après coup. Un document rattaché à une pièce n'est pas montré au client pour autant : le partage reste un choix à part. | Fait (lot 6, 2026-12-31). Le dépôt (`POST /api/v1/documents/upload`) accepte `pieceCode` ; une pièce que le type n'attend pas est refusée (400) et rien n'est enregistré. `PATCH /api/v1/documents/{id}/piece` rattache ou détache après coup, avec les droits du document. Dans l'onglet documents, le dépôt propose « Pièce attendue » (« Aucune pièce » par défaut) et chaque document de la liste porte le même choix. Un document resté rattaché à une pièce que l'agence a retirée de sa liste le dit (« Pièce retirée de la liste »). Le partage avec le client n'est pas touché. | `DocumentService.upload`, `setPiece`, `DocumentController`, `DocumentResponse.pieceCode` ; `document-upload.component`, `document-list.component` et leurs specs, parcours 50 |
| EX-CRM-062 | L'aperçu de la liste doit montrer l'avancement des pièces (« Pièces reçues : N sur M »), lu avec le résumé de la page en un nombre constant de requêtes. | Fait (lot 6, 2026-12-31). Le résumé d'un dossier (`GET /api/v1/dossiers/summaries`) porte `pieces` (`received`, `total`), absent pour un type sans pièce. L'aperçu de la liste montre « Pièces reçues : N sur M ». Le nombre de requêtes est le même pour deux et dix dossiers. | `DossierSummaryService`, `DossierSummaryResponse`, `DossierPieceService.progress`, `DossierPiecesBackendE2ETest` ; `utils/dossier-summary.ts` (`summaryPieces`), `dossiers.component.html`, parcours 50 |
| EX-CRM-063 | L'administrateur de l'agence doit pouvoir ajuster la liste des pièces d'un type dans « Règles des dossiers » : ajouter une pièce, en retirer une, la renommer, changer l'ordre, et revenir au modèle système. Retirer une pièce de la liste ne doit supprimer ni document ni mention : elle cesse seulement d'être comptée. | Fait (lot 6, 2026-12-31). Carte « Pièces attendues » de l'écran « Règles des dossiers », pour le type choisi : renommer, ajouter, monter, descendre, retirer, enregistrer ; « Revenir au modèle d'Atlas » se confirme. `GET /api/v1/dossier-piece-rules` (lecture pour tous les rôles de l'agence), `PUT` et `DELETE /api/v1/dossier-piece-rules/{caseType}` (administrateur). Une liste compte 1 à 20 pièces, un libellé 120 caractères au plus, sans doublon ; une liste invalide est refusée (400) et ne change rien. Une pièce ajoutée par l'agence reçoit un code `AG_…` qu'elle garde quand on la renomme. La liste vaut pour tous les dossiers du type, y compris ceux déjà ouverts. Limites : une liste ne peut pas être vide ; une pièce du modèle retirée puis rajoutée à la main reçoit un nouveau code, les documents rattachés à l'ancien ne comptent plus tant qu'on n'est pas revenu au modèle ; un utilisateur qui n'est pas administrateur voit les boutons et reçoit un refus expliqué. | `pieces/DossierPieceRuleService.java`, `DossierPieceRuleEntity`, `DossierPieceRulesBackendE2ETest` ; `pages/workflow-admin/piece-rules.component.ts` et sa spec, parcours 50 |

Pièces attendues, modèle système (EX-CRM-058). Le code d'une pièce ne change jamais ; son libellé peut être ajusté par l'agence.

| Type | Titre de la carte | Pièces, dans l'ordre |
|---|---|---|
| `CRM_LEAD_BUY` | Pièces de l'acquéreur | Pièce d'identité (CIN) `ID_CARD` ; Accord de principe de la banque `BANK_AGREEMENT` ; Justificatif d'apport `DOWN_PAYMENT_PROOF` |
| `CRM_LEAD_RENT` | Pièces du locataire | Pièce d'identité (CIN) `ID_CARD` ; Contrat de travail `WORK_CONTRACT` ; Trois derniers bulletins de paie `PAYSLIPS` ; Attestation de salaire `SALARY_CERTIFICATE` |
| `CRM_MANDATE_SALE` | Pièces du bien | Titre foncier `LAND_TITLE` ; Plan cadastral `CADASTRAL_PLAN` ; Attestation du syndic `SYNDIC_CERTIFICATE` ; Pièce d'identité du propriétaire `OWNER_ID` ; Mandat signé `SIGNED_MANDATE` |
| `CRM_MANDATE_RENT` | Pièces du bien | Titre foncier `LAND_TITLE` ; Attestation du syndic `SYNDIC_CERTIFICATE` ; Pièce d'identité du propriétaire `OWNER_ID` ; Mandat signé `SIGNED_MANDATE` |

Après le lancement, hors du périmètre décidé (D9) ; les pièces attendues en sont sorties par la décision D14 (lot 6). Ces sujets demandent de nouvelles données ou changent une règle ; ils ne sont pas numérotés tant qu'ils ne sont pas décidés.

| Sujet | Ce qui manque aujourd'hui | Ce qu'il faut trancher avant |
|---|---|---|
| Financement de l'acquéreur, solvabilité du locataire | Aucune donnée de ce genre dans le serveur | Qui les voit (question Q4) ; avis du juriste : ce sont des données personnelles financières, à exclure par défaut des exports, de l'API publique, des webhooks, de MCP, de l'assistant et de l'espace client |
| Prix et conditions du mandat (estimation, net vendeur) | Le calcul du net vendeur existe pour la bourse aux mandats | Une seule estimation de référence |
| Workflow propre au mandat de location | Le mandat de location suit les étapes du mandat de vente, jusqu'à « Compromis signé » | Question Q5 ; reprise des mandats de location en cours |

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

### UC-CRM4 — L'agent retrouve ses dossiers par type

- **Déclencheur :** l'agent ouvre Dossiers et choisit un type.
- **Scénario nominal :** 1. La liste montre le nombre de dossiers de chaque type. 2. Il choisit « Mandat de vente » : le filtre d'étape et les colonnes du tableau deviennent ceux du mandat, dans l'ordre du workflow de son agence. 3. Chaque ligne montre le bien confié, le prix affiché et la prochaine échéance. 4. Il ouvre un dossier : l'en-tête dit « Mandat de vente », « Vendeur » et le prix affiché ; la fiche montre le bien, le mandat, sa diffusion et les acquéreurs de l'agence pour ce bien.
- **Variantes et erreurs :** sans type choisi, la liste et le tableau gardent les six états communs. Dossier Prospect : la carte « Projet à préciser » propose Achat ou Location ; tout autre type est refusé. Mandat sans annonce : la carte des clients pour ce bien le dit.
- **Exigences :** EX-CRM-047 à 057.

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
| R-CRM-11 | Cible. Les étapes qu'un écran propose (filtre, colonnes du tableau) viennent toujours du serveur : workflow publié par l'agence, sinon modèle système. Aucune liste d'étapes n'est figée dans l'écran. | Partiel : fait pour le filtre de la liste et les colonnes du tableau quand un type est choisi (EX-CRM-050, lot 2 ; EX-CRM-052, lot 4), et pour les passages du tableau, toujours lus sur le serveur. Sans type choisi, les six états communs du filtre et du tableau restent écrits dans l'écran. |
| R-CRM-12 | Décision D13. Le type d'un dossier ne change que de Prospect vers Achat ou Location. Un mandat est toujours un nouveau dossier : il change de workflow et de nature d'opportunité (ADR 0015). | Fait (EX-CRM-057, lot 5) : `DossierCaseTypeService` |
| R-CRM-13 | L'expérience par type ajoute et ne retire rien : la carte de l'affaire, les accords (loi 09-08), les chances de conclure, l'alerte de doublon, l'agent et le dernier appel restent sur la fiche de tous les types. | Fait (lot 5) : rien n'est retiré de la fiche ; `dossier-detail.component.spec.ts` |
| R-CRM-14 | Les pièces attendues informent, elles ne bloquent rien : aucun passage d'étape n'exige une pièce. En faire une condition serait une règle du workflow de l'agence, à décider à part. | Fait (lot 6) : aucun passage d'étape ne lit les pièces ; `DossierPiecesBackendE2ETest` (un dossier d'achat sans pièce reçue passe à l'étape suivante) |
| R-CRM-15 | Une pièce n'est reçue que par un fait vérifiable : un document du dossier, une mention « vue sur place » signée de l'agent et datée, ou le mandat signé en ligne sur Atlas par les deux parties. Rien n'est coché sans l'un des trois ; une date de signature déclarée n'en est pas un. | Fait (lot 6) : l'état est calculé à la lecture, aucune case à cocher n'est stockée ; `DossierPieceService.read`, `DossierPiecesBackendE2ETest` |
| R-CRM-16 | Les pièces sont des justificatifs personnels (identité, revenus, titre de propriété). Leur liste et leur état se lisent avec les droits du dossier. Le lot 6 n'ajoute les pièces à aucune sortie : ni l'export des dossiers, ni l'API publique et les webhooks, ni la connexion MCP, ni l'espace client. Deux traces suivent des règles qui existaient : la ligne d'historique d'une mention « vue sur place » est interne à l'agence, comme toute ligne écrite par le serveur, et l'assistant la lit quand il lit les dernières activités d'un dossier ; l'export des données de l'agence, réservé à son administrateur, décrit les documents et porte donc le code de la pièce. Rattacher un document à une pièce ne le partage pas avec le client. | Fait (lot 6) : `DossierPieceController` (ADMIN, PRO), `ActivityService.logActivity` (visibilité interne), `DossierScopeGuard` (la mention « vue sur place » est gardée comme tout élément d'un dossier) ; `DossierPiecesBackendE2ETest` (propriétaire, autre agence, agent borné à ses dossiers). Durée de conservation : question Q6 |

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
| Pièce attendue | `document.piece_code`, `dossier_piece_seen`, `dossier_piece_rule` | V269 | Quel document justifie quelle pièce ; quelle pièce l'agent a vue sur place, par qui et quand (une mention par dossier et par pièce) ; la liste que l'agence a réglée pour un type (code, libellé, rang). L'état « reçue » n'est pas stocké |

### 6.2 Types de dossier et workflows système

| Type | Libellé | États (ordre du workflow système) |
|---|---|---|
| `CRM_LEAD` | Prospect | Nouveau, En qualification, Qualifié, Visite planifiée, Gagné, Perdu |
| `CRM_LEAD_BUY` | Achat | Comme `CRM_LEAD` |
| `CRM_LEAD_RENT` | Location | Comme `CRM_LEAD` |
| `CRM_MANDATE_SALE`, `CRM_MANDATE_RENT` | Mandat de vente, de location | Mandat à signer, Mandat signé, En commercialisation, Visite planifiée, Visite effectuée, Offre reçue, Négociation, Compromis signé, Gagné, Perdu |
| `CRM_LEAD_B2B_DEMO` | Démo B2B | Nouvelle demande, Qualifiée, Démo planifiée, Démo réalisée, Gagnée, Perdue (retours en arrière réservés aux managers) |

Une agence peut publier son propre workflow pour un type (`workflow_definition`) ; il remplace alors le modèle système.

Les libellés ci-dessus sont ceux du référentiel que le serveur crée pour chaque agence (`ReferentialSeedingService`), relus le 2026-12-31. Ce tableau disait « Générique », « En vente » et « Visite faite » : le premier mot n'est écrit dans aucun écran, les deux autres ne venaient que d'une liste écrite dans l'écran (`utils/activity-view.ts`) et de la page d'aide, alignées au lot 1 (EX-CRM-048, décisions D10 et D11). Le référentiel nomme encore les types « Prospect Achat » et « Prospect Location » ; les écrans écrivent « Achat » et « Location ».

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
| `GET` | `/api/v1/dossiers/{id}/pieces` | ADMIN, PRO | Pièces attendues du dossier, dans l'ordre, avec leur état et leur preuve ; liste vide pour un type sans pièce ; 404 hors agence ou hors de « mes dossiers » |
| `PUT`, `DELETE` | `/api/v1/dossiers/{id}/pieces/{code}/seen` | ADMIN, PRO | Pose ou retire la mention « vue sur place » ; 400 pièce que le type n'attend pas ; 402 agence en lecture seule |
| `POST`, `PATCH` | `/api/v1/documents/upload` (`pieceCode`), `/api/v1/documents/{id}/piece` | ADMIN, PRO | Dépôt pour une pièce ; rattachement ou détachement (`pieceCode` vide) ; 400 pièce que le type n'attend pas |
| `GET`, `PUT`, `DELETE` | `/api/v1/dossier-piece-rules`, `/api/v1/dossier-piece-rules/{caseType}` | Lecture : ADMIN, PRO ; écriture : ADMIN | Listes de l'agence par type, avec le modèle ; 400 liste vide, plus de 20 pièces, libellé vide, trop long ou en double, type sans pièce ; 403 ; 402 |
| `POST` | `/api/v1/contacts/import/preview`, `/simulate`, `/api/v1/contacts/import` | ADMIN, MANAGER | Aperçu, simulation, bilan ; `rowModes`, `corrections`, `consentOrigin`, `consentChannels`, `consentType` |
| `POST` | `/api/v1/companies/import/preview`, `/simulate`, `/api/v1/companies/import` | ADMIN, MANAGER | Idem, sans accord |
| `POST` | `/api/v1/leads/import/preview`, `/simulate`, `/api/v1/leads/import` | ADMIN, MANAGER | Idem ; `caseType` pour un import de dossiers |
| `GET` | `/api/v1/leads/import/history[/{id}]` | ADMIN, PRO | Historique des imports |
| `GET`, `POST` | `/api/v1/imports`, `/api/v1/imports/{id}/cancel` | ADMIN, MANAGER | Imports des 14 derniers jours ; 409 après 14 jours ou déjà annulé, 404 hors agence |

Cible de l'expérience par type (§ 4.9). Les lots 2 à 6 sont codés (2026-12-31) ; les routes du lot 6 sont dans le tableau ci-dessus.

| Lot | Besoin | Proposition | Rôle |
|---|---|---|---|
| 2 (fait) | Filtrer sur l'étape exacte | Paramètre `statusCode` sur `GET /api/v1/dossiers`, à côté de `status` qui reste. Un nom d'état hérité vaut son code (`NEW` se lit `CRM_NEW`) ; une étape inconnue rend une liste vide, sans erreur. | ADMIN, PRO |
| 2 (fait) | Nombre de dossiers par type, et par étape du type choisi | `GET /api/v1/dossiers/facets?leadPhone&annonceId&leadSource&q&assignee&caseType`, avec les mêmes filtres et les mêmes droits que la liste. Réponse : `total` (tous types), `types` (`caseType`, `count` ; les types sans dossier ne sont pas rendus), `statuses` (les six états communs, comptés dans le type choisi), `stages` (avec `caseType` seulement). Lecture seule : une requête groupée, plus le référentiel des libellés quand un type est choisi. | ADMIN, PRO |
| 2 (fait autrement) | Étapes ordonnées d'un type, avec leur libellé | Dans la réponse de `facets` : `stages` porte `statusCode`, `label`, `stage` (OPEN, WON, LOST ; vide pour une étape hors workflow) et `count`, dans l'ordre du workflow. Une requête de moins pour l'écran ; `allowed-status-codes?caseType=` ne change pas. | ADMIN, PRO |
| 3 (fait) | Recherche ou bien confié, chiffre clé, prochaine action pour une page de dossiers | `GET /api/v1/dossiers/summaries?ids=1,2,3` (cent identifiants au plus ; 400 sans identifiant ou au-delà). Réponse : une entrée par dossier visible, dans l'ordre demandé, avec `caseType`, `subject` (`kind` SEARCH ou PROPERTY, `title`, `categories`, `surface`, `rooms`, `bedrooms`, `cities`, `districts`), `amount` (`value`, `currency`, `kind` BUDGET_MAX, RENT_MAX, LISTED_PRICE ou ASKED_RENT) et `next` (`kind` APPOINTMENT ou TASK, `id`, `title`, `place`, `at`, `late`). Lecture seule, nombre de requêtes constant ; `DossierResponse` ne change pas. | ADMIN, PRO |
| 5 (fait) | Préciser un prospect en Achat ou Location | `POST /api/v1/dossiers/{id}/case-type` ; 400 pour tout autre type | ADMIN, PRO |
| 6 (fait) | Avancement des pièces dans le résumé | `pieces` (`received`, `total`) dans chaque entrée de `GET /api/v1/dossiers/summaries`, absent pour un type sans pièce | ADMIN, PRO |

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/dossiers` | Dossiers | Liste et colonnes par étape, chaque colonne chargée à part ; une carte posée dans Gagné ou Perdu ouvre le dossier pour conclure ; bouton « Archivés » (admin). Cible (§ 4.9) : filtre par type avec compteurs, étapes et colonnes du type choisi, lignes et aperçu selon le type |
| `/pro/dossiers/:id` | Fiche dossier | En-tête (nom, appel, ligne des étapes, boutons de passage) et cinq onglets : Suivi, Rendez-vous, Compromis, Client, Activité ; carte de l'affaire (personne, campagne, comptes). Cible (§ 4.9) : repère du type, rôle et chiffre clé dans l'en-tête, onglet documents au nom du type, cartes du mandat, une seule carte « Prochaine action » |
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
| CA-CRM-13 | EX-CRM-047 | Étant donné un mandat de location, quand l'agent ouvre sa fiche, alors le titre dit « Mandat de location » et le rôle « Bailleur » ; un dossier de location dit « Location » et « Locataire ». | Écrit : Vitest (`dossier-types.spec.ts`, `dossier-detail.component.spec.ts`, `dossiers.component.spec.ts`, `kanban-board.component.spec.ts`), parcours `23-dossier-suivi` |
| CA-CRM-14 | EX-CRM-048 | Étant donné un dossier de mandat à l'étape `CRM_LISTED`, alors la carte de statut, le journal d'activité et le filtre écrivent le même libellé, celui du référentiel de l'agence. | Écrit : Vitest (`dossier-stages.spec.ts`, `stage-labels.service.spec.ts`, `kanban-board.component.spec.ts`) |
| CA-CRM-15 | EX-CRM-049 | Étant donné « mes dossiers » activé, quand un agent ouvre la liste, alors les compteurs par type ne comptent que ses dossiers, et leur somme est le total de la liste. | Écrit : E2E serveur (`DossierFacetsBackendE2ETest`), Vitest (`dossiers.component.spec.ts`, `dossier-api.service.spec.ts`) |
| CA-CRM-16 | EX-CRM-050 | Étant donné deux mandats, l'un à « Offre reçue », l'autre à « Négociation », quand l'agent filtre sur « Offre reçue », alors seul le premier s'affiche. Étant donné une agence qui a publié son workflow pour le type, alors le filtre propose ses étapes, dans son ordre. | Écrit : E2E serveur (`DossierFacetsBackendE2ETest`), Vitest (`dossiers.component.spec.ts`), parcours 47 (`47-dossiers-filtre-par-type.spec.ts`) |
| CA-CRM-17 | EX-CRM-051 | Étant donné une page de dix dossiers, quand elle s'affiche, alors le résumé est lu en une requête, et un agent ne reçoit rien pour un dossier qu'il n'a pas le droit de voir. | Écrit : E2E serveur (`DossierSummariesBackendE2ETest`, dont le nombre de requêtes égal pour deux et dix dossiers), Vitest (`dossiers.component.spec.ts`, `dossier-summary.spec.ts`, `mobile-dossier-card.component.spec.ts`, `dossier-api.service.spec.ts`, `kanban-board.component.spec.ts` pour les cartes du tableau), parcours 48 (`48-dossiers-colonnes-par-type.spec.ts` : liste, aperçu, carte sur téléphone, et cartes du tableau) |
| CA-CRM-18 | EX-CRM-052 | Étant donné le tableau des mandats de vente, quand l'agent dépose une carte sur une étape que le workflow ne permet pas, alors le passage est refusé et la carte revient ; sur un passage soumis à accord, la demande attend un manager. | Écrit : Vitest (`kanban-board.component.spec.ts`, `dossiers.component.spec.ts`, `dossier-status-card.component.spec.ts`), parcours 49 (`49-kanban-par-type.spec.ts` : colonnes du mandat de vente, passage refusé, passage permis, perte après défilement, passage soumis à accord), parcours 13 (règle retirée par l'agence : le tableau refuse) et 46 (colonne pleine, avec un type) |
| CA-CRM-19 | EX-CRM-054 | Étant donné un lien vers l'onglet documents d'un dossier de location, alors il ouvre l'onglet « Bail et documents ». | Écrit : Vitest (`dossier-detail.component.spec.ts`), parcours 23 (`23-dossier-suivi.spec.ts`) |
| CA-CRM-20 | EX-CRM-055 | Étant donné un mandat sans annonce, alors la carte des clients pour ce bien dit qu'il faut d'abord publier l'annonce. | Écrit : Vitest (`dossier-mandate.component.spec.ts`), parcours 06 (`06-proprietaire-mandat.spec.ts`), E2E serveur (`DossierMandateSheetBackendE2ETest`) |
| CA-CRM-21 | EX-CRM-057 | Étant donné un dossier Prospect qualifié, quand l'agent le précise en Achat, alors il garde son étape et son numéro et l'historique porte le changement. Quand il le précise en Location, alors son opportunité, créée comme un achat par défaut, devient une location. Étant donné une demande vers un mandat, alors elle est refusée. | Écrit : E2E serveur (`DossierCaseTypeChangeBackendE2ETest`), Vitest (`dossier-type-choice.component.spec.ts`, `dossier-detail.component.spec.ts`), parcours 23 (prospect précisé en Location) |
| CA-CRM-22 | EX-CRM-058 | Étant donné un dossier de chaque type, quand on lit ses pièces, alors la liste est celle du modèle, dans l'ordre ; un prospect n'en a aucune. | Écrit : E2E serveur (`DossierPiecesBackendE2ETest`), Vitest (`dossier-pieces.component.spec.ts`) |
| CA-CRM-23 | EX-CRM-059, EX-CRM-060 | Étant donné un dossier d'achat, quand l'agent déclare la pièce d'identité vue sur place, alors elle est reçue, signée de son nom et datée, la jauge passe à « 1 sur 3 » et l'historique porte la ligne. Quand il retire la mention, alors la pièce redevient attendue. Étant donné un mandat signé en ligne sur Atlas par les deux parties, alors « Mandat signé » est reçue sans geste. Étant donné un mandat dont la signature papier est seulement déclarée, ou signé en ligne par une seule partie, alors « Mandat signé » reste attendue. | Écrit : E2E serveur (`DossierPiecesBackendE2ETest`), Vitest (`dossier-pieces.component.spec.ts`), parcours 50 (`50-pieces-attendues.spec.ts`, dont l'accessibilité en clair et en sombre) |
| CA-CRM-24 | EX-CRM-061 | Étant donné un dépôt pour « Accord de principe de la banque », alors la pièce est reçue et montre le nom du fichier ; quand le document est supprimé ou détaché, alors elle redevient attendue. Étant donné une pièce que le type n'attend pas, alors le dépôt est refusé. Le document n'est pas partagé avec le client. | Écrit : E2E serveur (`DossierPiecesBackendE2ETest`), Vitest (`document-upload.component.spec.ts`, `document-list.component.spec.ts`), parcours 50 |
| CA-CRM-25 | EX-CRM-062 | Étant donné une page de dix dossiers, alors l'avancement des pièces vient avec le résumé, en autant de requêtes que pour deux dossiers, et l'aperçu montre « Pièces reçues : N sur M ». | Écrit : E2E serveur (`DossierPiecesBackendE2ETest`), Vitest (`dossier-summary.spec.ts`), parcours 50 |
| CA-CRM-26 | EX-CRM-063 | Étant donné l'administrateur d'une agence, quand il renomme, ajoute, retire et réordonne les pièces d'un type, alors les dossiers du type, ouverts ou non, suivent la liste et aucun document n'est supprimé ; quand il revient au modèle, alors la liste d'Atlas s'applique de nouveau. Étant donné un agent, alors l'écriture est refusée ; étant donné une autre agence, alors sa liste ne change pas. | Écrit : E2E serveur (`DossierPieceRulesBackendE2ETest`), Vitest (`piece-rules.component.spec.ts`, `workflow-rules.spec.ts`), parcours 50 |

## 13. Indicateurs

- Part des dossiers qualifiés dont la personne a été choisie parmi les propositions (doublons évités).
- Part des leads avec une campagne d'origine.
- Nombre de comptes ouverts et clos par mois, par type.
- Lignes ignorées et avertissements par import de contacts.

## 14. Décisions et questions ouvertes

Adel a tranché les huit questions de la première version le 2026-12-27. Les exigences concernées décrivent désormais la cible ; leur état dit où en est le code. L'import guidé, codé le 2026-12-28, a posé trois questions (Q1 à Q3), tranchées par Adel le même jour. L'expérience par type (§ 4.9) a posé sept questions le 2026-12-31 : Adel en a tranché cinq le même jour (D9 à D13) ; deux questions restent ouvertes pour l'après-lancement (Q4, Q5).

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

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D9 | Jusqu'où aller avant le lancement pour l'expérience par type ? | Les lots 1 à 5 du § 4.9 (EX-CRM-047 à 057), sans nouvelle donnée à enregistrer. Les pièces attendues, le financement, la solvabilité, l'estimation et le workflow du mandat de location viennent après le lancement | 2026-12-31 | Adel |
| D10 | Libellé du type `CRM_LEAD` : « Générique » ou « Prospect » ? | « Prospect ». C'est déjà le mot du référentiel créé par le serveur, de la page Règles des dossiers et des Campagnes ; « Générique » n'était écrit que dans cette spec (§ 6.2, corrigé) | 2026-12-31 | Adel |
| D11 | Libellés des étapes du mandat : « En vente » et « Visite faite », ou « En commercialisation » et « Visite effectuée » ? | Ceux du référentiel de l'agence, que la carte de statut affiche déjà : « En commercialisation » (juste aussi pour un mandat de location) et « Visite effectuée ». Le journal d'activité et la page d'aide s'alignent au lot 1 (EX-CRM-048) | 2026-12-31 | Adel |
| D12 | Une seule carte « Prochaine action » à la place de « Prochain rendez-vous » et « À faire maintenant » ? | Oui (EX-CRM-056) | 2026-12-31 | Adel |
| D13 | Changement de type limité à Prospect vers Achat ou Location ? | Oui ; un bien confié reste un nouveau dossier de mandat (EX-CRM-057, R-CRM-12) | 2026-12-31 | Adel |
| D14 | Faut-il attendre le lancement pour les pièces attendues par type ? | Non : le lot 6 est engagé (EX-CRM-058 à 063). D9 reste valable pour le financement, la solvabilité, l'estimation et le workflow du mandat de location | 2026-12-31 | Adel |

Questions ouvertes, à trancher avant d'engager les sujets reportés après le lancement (§ 4.9) :

| ID | Question | Piste |
|---|---|---|
| Q4 | Qui voit le financement d'un acquéreur et la solvabilité d'un locataire ? | L'agent du dossier et les managers, après avis du juriste |
| Q5 | Le mandat de location doit-il avoir son propre workflow (candidature, accord du bailleur, bail signé) ? | Sur demande des agences pilotes, avec une reprise des mandats en cours répétée sur une copie de la production |
| Q6 | Combien de temps l'agence garde-t-elle les justificatifs d'un dossier clôturé (identité, bulletins de paie) ? | À fixer avec le juriste (loi 09-08) ; le lot 6 n'efface rien de lui-même |
| Q7 | Le client peut-il déposer lui-même ses pièces depuis l'espace client ? | Dans un second temps, après le lot 6 : l'espace client ne montre aujourd'hui que ce que l'agent partage |

Note de migration, relevée le 2026-12-27 : V236 et V237 ajoutent des clés étrangères sur des lignes existantes sans retirer d'abord les orphelines, et V236 supprime des lignes de `contact_opportunity` sans retour possible. Les clés de D1 auront le même risque. Une répétition sur une copie de la préproduction est conseillée avant de passer ces migrations à la main (ADR 0007).
