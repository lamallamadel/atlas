# SF-19 Fichiers Google Drive et OneDrive : joindre au dossier les documents déjà rangés dans le cloud

> **Type** : TO-BE  
> **Statut** : Brouillon. Rien n'est livré. Vague B (février 2027), décision du 2026-12-15.  
> **Source de vérité** : Oui (liens et copies de fichiers Drive et OneDrive dans les dossiers)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-15, sur `master` au commit `cfae93f`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-15_socle_integrations.md`  
- Documents du dossier (`document`, `document_version`) et document du mandat (SF-07)

## 1. En bref

Les agences rangent déjà titres fonciers, plans, photos et compromis dans Google Drive ou OneDrive (souvent SharePoint pour les agences sous Microsoft 365). Elles veulent les joindre à un dossier sans télécharger puis renvoyer chaque fichier, et pouvoir ranger les documents d'Atlas dans leur cloud. Cette spec propose : **joindre** un fichier du cloud à un dossier (lien ou copie, au choix), et **déposer** dans le cloud un document produit par Atlas (mandat signé, fiche de visite).

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent, manager, administrateur | `PRO`, `MANAGER`, `ADMIN` | Relie son Drive ou son OneDrive, joint des fichiers, dépose des documents |
| Administrateur | `ADMIN` | Choisit le dossier cloud de l'agence où les documents d'Atlas sont déposés |

## 3. Périmètre

**Inclus :** sélecteur de fichiers de l'éditeur (Google Picker, sélecteur OneDrive et SharePoint) ; lien ou copie ; dépôt d'un document Atlas dans un dossier cloud ; ouverture du fichier depuis le dossier.

**Exclu :** synchronisation complète d'une arborescence ; édition des fichiers dans Atlas ; Dropbox (à rediscuter selon la demande).

## 4. Exigences et parcours

| ID | Exigence | État |
|---|---|---|
| EX-FIC-001 | Un membre doit pouvoir relier Google Drive ou OneDrive avec un accès limité aux fichiers qu'il choisit, quand l'éditeur le permet. | À faire |
| EX-FIC-002 | Depuis les documents d'un dossier, le membre doit pouvoir choisir un ou plusieurs fichiers dans le sélecteur de l'éditeur. | À faire |
| EX-FIC-003 | Pour chaque fichier, le membre doit choisir « Lien » (le fichier reste dans le cloud, Atlas garde son nom, son type et son adresse) ou « Copie » (Atlas en garde une version, comme un document téléversé). | À faire |
| EX-FIC-004 | Un fichier lié doit s'ouvrir dans le cloud depuis le dossier ; un membre sans droit de lecture chez l'éditeur voit le message de l'éditeur, pas le fichier. | À faire |
| EX-FIC-005 | Un fichier lié devenu introuvable (supprimé, droits retirés) doit apparaître « Fichier introuvable dans Drive » sans casser le dossier. | À faire |
| EX-FIC-006 | Une copie doit respecter la taille maximale et les types de fichiers acceptés pour les documents du dossier. | À faire |
| EX-FIC-007 | Le membre doit pouvoir déposer un document d'Atlas (mandat, fiche de visite, offre) dans un dossier de son cloud ou dans le dossier cloud de l'agence. | À faire |
| EX-FIC-008 | L'administrateur doit pouvoir choisir un dossier cloud de l'agence ; un dépôt y crée un sous-dossier au nom du dossier Atlas. | À faire |
| EX-FIC-009 | Le partage d'un fichier lié reste réglé chez l'éditeur : Atlas ne change jamais les droits de partage d'un fichier. | À faire |

### UC-FIC1 — Un agent joint le titre foncier depuis Drive

- **Déclencheur :** « Ajouter depuis Drive » dans les documents du dossier.
- **Scénario nominal :** 1. Le sélecteur de Google s'ouvre. 2. L'agent choisit le PDF et « Copie ». 3. Le document apparaît dans le dossier avec la mention « Copié depuis Drive le 15/02/2027 ».
- **Variantes et erreurs :** fichier de 60 Mo au-delà de la limite : « Ce fichier dépasse la taille permise pour une copie. Ajoutez-le en lien. » Fichier Google Docs natif : la copie est faite en PDF.
- **Exigences :** EX-FIC-002, 003, 006.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-FIC-01 | Atlas ne lit que les fichiers choisis par le membre (autorisation limitée aux fichiers choisis quand l'éditeur la propose, par exemple `drive.file` chez Google). | Fournisseurs |
| R-FIC-02 | Atlas ne modifie, ne déplace, ne supprime et ne partage aucun fichier existant du cloud ; il ne fait que créer les fichiers qu'il dépose. | Fournisseurs |
| R-FIC-03 | Une copie est un document Atlas comme un autre : elle reste si le membre déconnecte le cloud ou quitte l'agence. Un lien reste aussi, mais ne s'ouvre plus que pour ceux qui ont les droits chez l'éditeur. | Documents du dossier |

## 6. Modèle de données

Sur `document` : `storage` (`ATLAS` ou `LINK`), `external_provider`, `external_file_id`, `external_url`, `external_name`, `copied_from` (adresse et date). Sur l'agence : `cloud_folder_id` et `cloud_provider`.

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER | Visiteur |
|---|---|---|---|---|---|
| Relier son cloud, joindre, déposer | Oui | Oui | Oui, sur ses dossiers | Non | Non |
| Choisir le dossier cloud de l'agence | Oui | Non | Non | Non | Non |

## 8. API

Proposition : `GET /api/v1/integrations/files/picker-token` (jeton court pour le sélecteur), `POST /api/v1/dossiers/{id}/documents/from-cloud` (`mode` = `LINK` ou `COPY`), `POST /api/v1/documents/{id}/export-to-cloud`, `PUT /api/v1/integrations/files/org-folder` (`ADMIN`).

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/integrations` | Cartes Google Drive et OneDrive | Relier ; onglet Agence : dossier cloud |
| Documents du dossier (existant) | « Ajouter depuis Drive ou OneDrive », « Déposer dans le cloud » | Joindre, déposer |

## 10. Notifications

Aucune.

## 11. Conformité et sécurité

R-FIC-01 limite l'accès aux fichiers choisis. Une copie suit la conservation des documents du dossier. Les liens n'exposent rien à qui n'a pas les droits chez l'éditeur (EX-FIC-004). Le reste suit SF-15.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-FIC-001 | EX-FIC-003 | Étant donné un fichier choisi en « Lien », alors le dossier garde son adresse et aucune copie n'est stockée. | Sans test |
| CA-FIC-002 | EX-FIC-005 | Étant donné un fichier lié supprimé chez Google, quand le dossier s'affiche, alors le document porte « Fichier introuvable dans Drive » et le dossier s'affiche normalement. | Sans test |
| CA-FIC-003 | EX-FIC-006 | Étant donné un fichier au-delà de la taille permise, quand l'agent choisit « Copie », alors la copie est refusée avec le message prévu. | Sans test |
| CA-FIC-004 | EX-FIC-009, R-FIC-02 | Après un dépôt et des liens, aucun appel de modification des droits de partage n'a été fait vers l'éditeur. | Sans test |

## 13. Indicateurs

Documents joints depuis le cloud par dossier ; part des liens contre les copies ; dépôts de mandats signés dans le cloud.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-FIC-01 | Lien ou copie par défaut ? | Proposition : copie pour les pièces du dossier (titre, CIN), lien pour les dossiers photo volumineux ; choix à chaque fois | — | À décider |
| D-FIC-02 | Dépôt automatique du mandat signé dans le dossier cloud de l'agence ? | Proposition : au choix de l'administrateur, désactivé par défaut | — | À décider |
