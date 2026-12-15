# SF-24 Notion : les biens et les dossiers de l'agence dans sa base Notion

> **Type** : TO-BE  
> **Statut** : Brouillon. Rien n'est livré. Vague C (juillet à septembre 2027, décalée le 2026-12-15, CH-018) ; construit d'office (décision du 2026-12-15). L'usage précis de Notion par les agences est à confirmer (D-NTN-02).  
> **Source de vérité** : Oui (envoi d'Atlas vers Notion, liens de pages Notion)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-15, sur `master` au commit `cfae93f`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-15_socle_integrations.md`  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-22_google_sheets.md` (même principe de flux)

## 1. En bref

Des agences tiennent dans Notion leur wiki (procédures, modèles), et parfois une base de leurs biens ou de leurs projets de promotion. Cette spec propose deux choses simples : **tenir à jour une base Notion** avec les annonces ou les dossiers d'Atlas (comme le flux Google Sheets, SF-22), et **joindre une page Notion** à un dossier ou une annonce (compte rendu de visite, checklist). Le sens reste d'Atlas vers Notion.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Administrateur | `ADMIN` | Relie l'espace Notion de l'agence, choisit les pages partagées avec Atlas, crée les flux |
| Membres | `PRO`, `MANAGER` | Joignent une page Notion à un dossier |

## 3. Périmètre

**Inclus :** connexion OAuth à l'espace Notion de l'agence (l'administrateur choisit les pages qu'Atlas voit, comme Notion l'impose) ; flux d'annonces ou de dossiers vers une base Notion ; lien d'une page Notion sur un dossier ou une annonce, avec son titre.

**Exclu :** lecture de Notion vers Atlas ; copie du contenu des pages dans Atlas ; création de pages de procédures par Atlas.

## 4. Exigences et parcours

| ID | Exigence | État |
|---|---|---|
| EX-NTN-001 | L'administrateur doit pouvoir relier l'espace Notion de l'agence en choisissant les pages qu'Atlas peut voir. | À faire |
| EX-NTN-002 | Il doit pouvoir créer un flux vers une base Notion (nouvelle ou existante), avec les propriétés : titre, statut, agent, prix, ville, lien vers Atlas. | À faire |
| EX-NTN-003 | Chaque création ou changement de statut d'un objet du flux doit créer ou mettre à jour sa page dans la base dans les 5 minutes. | À faire |
| EX-NTN-004 | Les propriétés de données personnelles (téléphone, e-mail du client) ne doivent pas être proposées pour les flux de dossiers. | À faire |
| EX-NTN-005 | Un membre doit pouvoir joindre à un dossier ou une annonce le lien d'une page Notion partagée avec Atlas ; le titre s'affiche, la page s'ouvre dans Notion. | À faire |
| EX-NTN-006 | Une page retirée du partage ou supprimée doit mettre le flux en erreur, ou le lien en « Page introuvable », sans casser le dossier. | À faire |

### UC-NTN1 — Un promoteur suit ses lots dans Notion

- **Scénario nominal :** 1. L'administrateur relie Notion et partage la page « Projets ». 2. Il crée un flux « Annonces publiées » vers une nouvelle base. 3. Chaque annonce publiée ou vendue met à jour sa ligne.
- **Exigences :** EX-NTN-001 à 003.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-NTN-01 | Atlas n'écrit que dans les bases qu'il a créées ou que l'administrateur a choisies pour un flux. | Envoi Notion |
| R-NTN-02 | Atlas ne copie jamais le contenu d'une page Notion ; il garde l'identifiant, le titre et l'adresse. | Lien de page |

## 6. Modèle de données

`integration_notion_feed` (comme `integration_sheet_feed`, SF-22) ; liens de pages sur `document` avec `storage = LINK` et `external_provider = NOTION` (SF-19).

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER |
|---|---|---|---|---|
| Relier Notion, créer un flux | Oui | Non | Non | Non |
| Joindre une page Notion | Oui | Oui | Oui, sur ses dossiers | Non |

## 8. API

Proposition : `GET`/`POST`/`DELETE /api/v1/integrations/notion/feeds`, `GET /api/v1/integrations/notion/pages?q=` (pages partagées avec Atlas), `POST /api/v1/dossiers/{id}/documents/from-notion`.

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/integrations` onglet Agence | Carte Notion | Relier, flux |
| Documents du dossier et de l'annonce | « Joindre une page Notion » | Lier une page |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Flux en erreur | Les `ADMIN` | In-app | Non |

## 11. Conformité et sécurité

EX-NTN-004 tient les coordonnées des clients hors de Notion. Les pages visibles par Atlas sont choisies par l'agence dans Notion. Le reste suit SF-15.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-NTN-001 | EX-NTN-003 | Étant donné un flux d'annonces, quand une annonce passe à vendue, alors sa page Notion a le statut à jour. | Sans test |
| CA-NTN-002 | EX-NTN-004 | Étant donné la création d'un flux de dossiers, alors ni le téléphone ni l'e-mail ne sont proposés. | Sans test |
| CA-NTN-003 | EX-NTN-006 | Étant donné une page liée retirée du partage, quand le dossier s'affiche, alors le lien porte « Page introuvable ». | Sans test |

## 13. Indicateurs

Agences avec Notion relié ; flux actifs ; pages liées par mois.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-NTN-01 | Construire Notion d'office | Décidé | 2026-12-15 | Adel |
| D-NTN-02 | Que font les agences visées dans Notion ? Cette spec suppose un wiki et une base de biens ; à confirmer avec deux ou trois agences du pilote avant de développer. | À confirmer | — | Adel |
