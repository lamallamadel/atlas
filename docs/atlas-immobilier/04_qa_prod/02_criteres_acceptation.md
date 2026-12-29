# Critères d'acceptation et tests qui les prouvent

> **Type** : Référence  
> **Statut** : Validé  
> **Source de vérité** : Oui, pour les critères d'acceptation transverses et le test qui prouve chacun  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `1ceacaea` (noms de tests relus dans le code)  
> **Dépendances** :  
- `02_fonctionnel/specs/` (exigences `EX-` et critères propres à chaque spec)  
- `03_matrice_tracabilite.md` (tests par domaine, générée)  
- `01_plan_qualite_tests.md` (niveaux de test et CI)

Ce document reprend les scénarios d'acceptation du MVP (anciennement `03_e2e_acceptance_mvp.md`, lettres A à E) et ceux du cas d'usage propriétaire (PA, PB, PC, définis dans SF-06), avec un identifiant stable `CA-<domaine>-NNN` et le test automatique qui prouve chacun. L'ancienne lettre reste entre parenthèses pour retrouver les références existantes.

Un critère sans test est marqué **Sans test** : c'est un trou à combler, pas un critère abandonné.

## 1. Pro : annonces

| Id | Critère | Test qui le prouve |
|---|---|---|
| CA-ANN-001 (A1) | Une annonce créée par un utilisateur Pro est un brouillon, avec un score de qualité et une action de publication ; la création est tracée | `AnnoncePublicationBackendE2ETest.newAnnonceIsADraftWithQualityAndPublishAction` |
| CA-ANN-002 (A2) | Des photos ajoutées à un brouillon sont visibles, et l'une devient la photo principale | **Sans test dédié** ; couverture partielle : `AnnonceQualityServiceTest.uploadedPhotosCountToo`, `AccountBackendE2ETest.aPhotoIsUploadedReadAndRemoved` |
| CA-ANN-003 (A3) | Une annonce incomplète ne peut pas être publiée : refus 400 et statut inchangé | `AnnoncePublicationBackendE2ETest.incompleteAnnonceCannotBePublished` |
| CA-ANN-004 (A4) | Une annonce conforme publiée apparaît sur le portail | `AnnoncePublicationBackendE2ETest.publishedAnnonceIsOnThePortalAndSuspensionRemovesIt` ; parcours `04` |
| CA-ANN-005 (A5) | Une annonce suspendue disparaît du portail et des résultats publics | même test que CA-ANN-004 |
| CA-ANN-006 (A6) | Un doublon certain est refusé à l'agent ; un manager peut passer outre | `AnnoncePublicationBackendE2ETest.certainDuplicateNeedsAManagerOverride` |

## 2. Portail

| Id | Critère | Test qui le prouve |
|---|---|---|
| CA-POR-001 (B1) | La recherche publique ne renvoie que des annonces publiées | `AnnoncePublicationBackendE2ETest.publishedAnnonceIsOnThePortalAndSuspensionRemovesIt`, `PortalLeadMultiAgencyBackendE2ETest` (détail public des seules annonces publiées) |
| CA-POR-002 (B2) | Un ancien slug redirige (301) vers le slug canonique, avec la balise canonique | **Sans test** |
| CA-POR-003 (B3) | Un contact avec consentement crée un lead dans l'agence propriétaire de l'annonce, et seulement elle | `PortalLeadMultiAgencyBackendE2ETest.leadGoesToTheAgencyThatOwnsTheAnnonce` |
| CA-POR-004 (B4) | Sans consentement, le contact est refusé ; le consentement est enregistré avec sa preuve | `PortalLeadMultiAgencyBackendE2ETest.leadWithoutConsentIsRejected`, `contactConsentIsRecordedAsTransactionalWithProof` |
| CA-POR-005 (B5) | Un clic sur WhatsApp est compté avant la redirection | **Sans test** |
| CA-POR-006 (B6) | Un signalement arrive à la seule agence de l'annonce ; la suspension retire l'annonce et clôt les signalements | `AnnonceReportBackendE2ETest` (5 cas, dont `visitorReportReachesTheOwningAgencyOnce` et `onlyTheOwningAgencySeesTheReport`) |

## 3. Vitrine et pipeline démo B2B

| Id | Critère | Test qui le prouve |
|---|---|---|
| CA-VIT-001 (C1) | Une demande de démo avec consentement crée un dossier B2B dans l'organisation de la plateforme | `PortalLeadMultiAgencyBackendE2ETest.vitrineDemoGoesToThePlatformOrganisation`, `B2bDemoPipelineBackendE2ETest` |
| CA-B2B-001 (D1 à D4) | Le dossier de démo passe de nouveau à qualifié, planifié, fait, puis gagné ou perdu, avec une raison obligatoire pour la perte | `B2bDemoPipelineBackendE2ETest.demoGoesFromRequestToLost_withRulesOfThePipeline`, `SystemTransitionGuardTest` |

## 4. Propriétaire et bourse aux mandats (SF-06)

Le texte complet des critères est dans `02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md`.

| Id | Test qui le prouve |
|---|---|
| CA-PRO-001 (PA-1) | `OwnerSpaceBackendE2ETest.ownerSignsUpWithAPhoneCode_onceperNumber` |
| CA-PRO-002 (PA-2) | `OwnerSpaceBackendE2ETest.firstListingWaitsForModerationThenAppearsAsPrivateSeller` |
| CA-PRO-003 (PA-3) | `OwnerSpaceBackendE2ETest.leadOnAnOwnerListingReachesThatOwnerOnly` |
| CA-PRO-004 (PA-4) | `OwnerSpaceBackendE2ETest.ownerAndProRoutesAreSealedFromEachOther` |
| CA-PRO-005 (PA-5) | `OwnerConversationBackendE2ETest.ownerAndProspectExchangeMessages_throughTheLink`, `prospectPicksASlot_whichBooksTheVisit` |
| CA-PRO-011 à 018 (PB-1 à PB-8) | `MandateMarketplaceBackendE2ETest`, méthodes `pb1_…` à `pb8_` ; `ContactMaskerTest` pour PB-3 ; parcours `06` |
| CA-PRO-021 à 024 (PC-1 à PC-4) | `MandateFollowUpBackendE2ETest`, méthodes `pc1_…` à `pc4_` |

## 5. Mandat, abonnement, messages et marque

| Id | Critère | Test qui le prouve |
|---|---|---|
| CA-MAN-001 | Le document de mandat est figé, identique pour les deux parties, et une autre agence ne peut ni le lire ni le signer | `MandateSignatureBackendE2ETest.document_generatedFromMandate_frozen_sameForBothParties_escaped`, `otherAgency_cannotReadOrSign` |
| CA-MAN-002 | Signé par les deux parties, dans un ordre ou l'autre, le mandat devient actif et le document signé est classé | `MandateSignatureBackendE2ETest.ownerThenAgency_mandateActive_dossierSigned_signedDocumentFiled`, `agencyThenOwner_alsoCompletes` |
| CA-MAN-003 | Un mauvais code, un mauvais document ou l'absence de consentement sont refusés sans rien enregistrer | `MandateSignatureBackendE2ETest.wrongCode_wrongDocument_noConsent_areRefused_andNothingIsRecorded` |
| CA-MAN-004 | Tant que le modèle n'est pas validé par un avocat, la signature en ligne est refusée hors démo | `MandateSignatureBackendE2ETest.unvalidatedTemplate_refusedOutsideDemo` |
| CA-ABO-001 | Le prix fondateur divise par deux les 12 premiers mois, par virement et par carte | `BillingBackendE2ETest.theFounderPriceHalvesTheFirstTwelveMonthsByTransferAndByCard`, `BillingRulesTest` |
| CA-ABO-002 | Après le délai de grâce, l'agence passe en lecture seule mais peut encore consulter et payer | `BillingBackendE2ETest.afterTheGracePeriodTheAgencyIsReadOnlyButKeepsReadingAndPaying` ; parcours `09` |
| CA-MSG-001 | Les messages envoyés avec les comptes de l'agence ne sont pas comptés | `MessageQuotaBackendE2ETest.theAgencysOwnAccountIsNotCountedUntilAtlasSwitchesItToItsAccount` |
| CA-MSG-002 | Avec le compte Atlas, l'agence est prévenue à 80 % du quota, puis bloquée jusqu'à l'ajout d'un pack | `MessageQuotaBackendE2ETest.theMonthlyQuotaWarnsAt80PercentThenBlocksUntilAPackIsAdded`, `MessageQuotaRulesTest` |
| CA-MB-001 | Les couleurs de l'agence arrivent sur sa page du portail ; une couleur trop claire est refusée | `AgencyBrandingBackendE2ETest.theAgencyColoursReachItsPortalPageAndTooLightColoursAreRefused`, `BrandColorsTest` |
| CA-MB-002 | Le domaine propre de l'agence n'affiche sa page qu'une fois le DNS vérifié ; une autre agence ne peut ni le voir ni le modifier | `CustomDomainActionsBackendE2ETest.theDomainShowsTheAgencyPageOnlyOnceItsDnsIsVerified`, `anotherAgencyNeitherSeesVerifiesNorRemovesTheDomain` |

## 5 bis. Parrainage et affiliation (SF-14, proposé)

Les douze critères CA-PAR-001 à CA-PAR-012 sont dans `02_fonctionnel/specs/SF-14_parrainage_affiliation.md` § 12. Aucun n'a encore de test : le module n'est pas développé.

## 5 ter. Intégrations des utilisateurs et API publique ouverte (SF-15 à SF-24, brouillons)

Les critères propres à chaque intégration sont au § 12 de sa spec : CA-INT-001 à 011 (SF-15), CA-AGD-001 à 008 (SF-16), CA-MEL-001 à 009 (SF-17), CA-CTC-001 à 004 (SF-18), CA-FIC-001 à 004 (SF-19), CA-API-001 à 006 et CA-ZAP-001 (SF-20), CA-HUB-001 à 005 (SF-21), CA-SHT-001 à 003 (SF-22), CA-COL-001 à 003 (SF-23), CA-NTN-001 à 003 (SF-24). CA-AGD-001 à 008 ont un test (`CalendarSyncBackendE2ETest`, `CalendarNotConfiguredBackendE2ETest`, `CalendarRoundTripBackendE2ETest`) ; les autres domaines de cette liste suivent leur spec.

## 5 quater. Comptabilité de l'agence (SF-25, brouillon)

Les onze critères CA-CPT-001 à CA-CPT-011 sont dans `02_fonctionnel/specs/SF-25_comptabilite_agence.md` § 12 : pas de doublon après une réponse perdue, ordre des envois, aucune numérotation par Atlas, facture figée, ICE, période clôturée, totaux, trop-perçu, droits, isolation des agences, journal sans secret. Aucun n'a de test : le module n'est pas développé.

## 6. Non fonctionnel

| Id | Critère | Test qui le prouve |
|---|---|---|
| CA-SEC-001 (E1) | Une agence ne voit jamais les dossiers, annonces ou autres données d'une autre agence | `TenantIsolationSweepBackendE2ETest` |
| CA-SEC-002 (E2) | Un jeton expiré renvoie 401 | `SecurityBackendE2ETest.whenExpiredJWT_returns401` |
| CA-SEC-003 | Aucune donnée incohérente après un test E2E | `DataInvariants`, exécuté après chaque test E2E backend |
| CA-A11Y-001 | L'écran final de chaque parcours n'a aucune violation axe sérieuse, en thème clair et sombre | parcours `00` à `18` |

## 7. Trous à combler

| Id | Proposition |
|---|---|
| CA-ANN-002 | Test E2E : 3 photos ajoutées, la deuxième devient principale, l'ordre et la vignette sont rendus par l'API |
| CA-POR-002 | Test E2E : renommer une annonce, appeler l'ancien slug, attendre 301 et la nouvelle adresse |
| CA-POR-005 | Test E2E : appel de la route de clic WhatsApp, attendre 204 puis un compteur augmenté |
