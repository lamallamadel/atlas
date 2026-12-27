# SF-05 Publication des annonces : de la saisie à la diffusion

> **Type** : AS-IS  
> **Statut** : Validé (décrit le code)  
> **Source de vérité** : Oui (cycle de vie et règles de publication des annonces d'agence)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `7a93ba0`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/00_nomenclature_codes.md` § 4 (`ANN_STATUS`) et § 7 (modération, signalements)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md` (annonces de particuliers)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-10_assistants_ia.md` (doublons, fraude, lecture des photos)

Remplace `docs/archive/02_fonctionnel/10_ui_pro_listings_publication.md`.

## 1. En bref

L'agent saisit ou importe une annonce, la complète jusqu'au seuil de qualité, puis la publie. La publication passe par des contrôles de confiance (doublon, fraude) qu'un manager peut lever avec une raison tracée. Publiée, l'annonce apparaît sur le portail, dans les flux Mubawab et Avito et déclenche la recherche d'acquéreurs compatibles.

État : livré.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent | `PRO` / `AGENT` | Saisit, importe, publie, suspend, archive |
| Manager, administrateur | `MANAGER`, `ADMIN` | Lève un blocage de confiance, traite les signalements |
| Équipe Atlas | `SUPER_ADMIN` | Modère les annonces de particuliers (SF-06) |
| Visiteur | public | Signale une annonce (SF-01) |

## 3. Cycle de vie

| Statut | Visible sur le portail | Passages |
|---|---|---|
| `DRAFT` | Non | `ANN_T_PUBLISH` vers `PUBLISHED` si aucun critère bloquant ; `ANN_T_ARCHIVE` |
| `PUBLISHED` | Oui | `ANN_T_SUSPEND` (motif obligatoire) ; `ANN_T_ARCHIVE` |
| `SUSPENDED` | Non (redirection vers l'annonce de l'agence en mandat exclusif, R-PROP-05) | `ANN_T_PUBLISH` ; `ANN_T_ARCHIVE` |
| `ARCHIVED` | Non | aucun |

Une transition inexistante depuis le statut courant répond 409 ; une transition bloquée répond 400 (`POST /api/v1/annonces/{id}/transitions`). `ACTIVE` et `PAUSED` sont d'anciens noms de `PUBLISHED` et `SUSPENDED`, gardés en lecture.

## 4. Exigences

| ID | Exigence | État |
|---|---|---|
| EX-ANN-001 | La publication doit être refusée tant qu'un critère bloquant manque : titre de 10 caractères, description de 80, transaction, prix, ville, surface, photos (minimum réglable, 3 par défaut) | Livré |
| EX-ANN-002 | L'écran de l'annonce doit afficher un score de qualité sur 100 et la liste de ce qui manque | Livré |
| EX-ANN-003 | Un doublon certain ou une suspicion de fraude doit bloquer la publication ; un manager ou un administrateur peut lever le blocage avec une raison, tracée dans l'audit | Livré |
| EX-ANN-004 | Un signalement reçu du portail doit arriver à l'agence de l'annonce, qui l'écarte ou suspend l'annonce ; Atlas le voit aussi et peut suspendre (SF-26) | Livré |
| EX-ANN-005 | L'import Excel ou CSV doit d'abord proposer la correspondance des colonnes sans rien écrire, puis créer des brouillons ligne à ligne ; une ligne invalide n'écrit rien | Livré |
| EX-ANN-006 | Les annonces publiées doivent être diffusées dans les flux XML Mubawab et Avito, lus avec une clé d'API de l'agence | Livré |
| EX-ANN-007 | Le badge « Vérifié Atlas » doit être ajouté au texte des flux seulement si l'agence est vérifiée | Livré |
| EX-ANN-008 | Créer, modifier ou analyser les photos d'une annonce doit chercher les acquéreurs compatibles et prévenir l'agent du dossier une seule fois par couple annonce et acquéreur | Livré |
| EX-ANN-009 | Une fiche annonce imprimable doit porter l'en-tête de l'agence | Livré (SF-13) |
| EX-ANN-010 | La fraude et le doublon doivent être vérifiés pendant la saisie, sans rien enregistrer ; un loyer n'est jamais comparé à un prix de vente au m² | Livré |
| EX-ANN-011 | Un texte de description doit pouvoir être proposé avec ou sans photos, à partir des seuls faits déclarés ou vus ; il ne remplace rien sans l'accord de l'agent | Livré |
| EX-ANN-012 | Les doublons et risques de fraude non validés doivent se retrouver sur un écran qui les explique et permet de corriger, d'archiver ou de valider | Livré |
| EX-ANN-013 | La liste doit s'afficher avec aperçu (par défaut) ou en cartes, au choix de l'utilisateur, et dire ce qu'il reste à faire sur chaque bien | Livré |

## 5. Règles métier

| ID | Règle | Où |
|---|---|---|
| R-ANN-01 | Critères de qualité et poids | `AnnonceQualityService` |
| R-ANN-02 | Contrôles de confiance et levée | `AnnonceService.overrideTrust`, `POST /api/v1/annonces/{id}/trust/override` |
| R-ANN-03 | Signalements | `AnnonceReportService` |
| R-ANN-04 | Import | `ListingImportService` |
| R-ANN-05 | Diffusion | `SyndicationService`, `GET /api/public/v1/syndication/{mubawab,avito}` |
| R-ANN-06 | Acquéreurs compatibles | `ReverseMatchingService` |
| R-ANN-07 | Signaux à vérifier et leur validation | `TrustSignals`, colonne `annonce_analysis.to_check` |
| R-ANN-08 | Aide à la saisie | `ListingAssistService`, brain `fraud/`, `dupli/`, `vision/` |
| R-ANN-09 | Ce qu'il reste à faire | `ListingWorkService`, `utils/listing-todo.ts` |

## 6. Rôles et droits

| Action | Rôles autorisés (code) |
|---|---|
| Créer, modifier, publier, suspendre, archiver | `ADMIN`, `PRO` |
| Lever un blocage de confiance | `ADMIN`, `MANAGER`, `SUPER_ADMIN` |
| Supprimer | `ADMIN` |

## 7. Écrans

`/pro/annonces` (liste avec aperçu ou cartes), `/pro/annonces/a-verifier`, `/pro/annonces/new`, `/pro/annonces/:id` (onglets `?onglet=acheteurs|bien|photos|publication`), `/pro/annonces/:id/edit`.

## 8. Critères d'acceptation et tests

`ListingImportBackendE2ETest`, `AnnonceReportBackendE2ETest`, `TransitionMatrixBackendE2ETest` (transitions).

## 9. Questions ouvertes

- Réglage du nombre minimum de photos pour le lancement (3 aujourd'hui).
