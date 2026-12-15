# SF-22 Google Sheets : un tableau de suivi tenu à jour sans copier-coller

> **Type** : TO-BE  
> **Statut** : Brouillon. Rien n'est livré. Vague C (juillet à septembre 2027, décalée le 2026-12-15, CH-018), décision du 2026-12-15.  
> **Source de vérité** : Oui (envoi de données d'Atlas vers Google Sheets)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-15, sur `master` au commit `cfae93f`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-15_socle_integrations.md`  
- Export des leads existant (`addon.export`, SF-08)

## 1. En bref

Beaucoup de responsables d'agence suivent leur activité dans un tableur partagé avec un associé, un comptable ou un promoteur. Aujourd'hui, ils exportent un fichier et le recopient. Cette spec propose une **feuille Google tenue à jour** : l'administrateur choisit ce qu'elle contient (nouveaux dossiers, dossiers gagnés, rendez-vous, annonces) ; Atlas ajoute une ligne à chaque événement et peut réécrire la feuille entière à la demande. Le sens est unique : d'Atlas vers la feuille.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Administrateur, manager | `ADMIN`, `MANAGER` | Relient leur compte Google, choisissent la feuille et les colonnes |
| Lecteurs de la feuille | aucun | Consultent la feuille selon le partage réglé dans Google |

## 3. Périmètre

**Inclus :** création d'une feuille par Atlas ou choix d'une feuille existante ; flux « Nouveaux dossiers », « Dossiers gagnés et perdus », « Rendez-vous », « Annonces publiées » ; choix des colonnes ; réécriture complète à la demande.

**Exclu :** import depuis un tableur (l'import CSV et Excel existe déjà) ; écriture de la feuille vers Atlas ; Excel Online (à rediscuter).

## 4. Exigences et parcours

| ID | Exigence | État |
|---|---|---|
| EX-SHT-001 | Un administrateur ou un manager doit pouvoir relier son compte Google avec un accès limité aux feuilles créées ou choisies dans Atlas. | À faire |
| EX-SHT-002 | Il doit pouvoir créer un flux : type d'objet, colonnes, feuille (nouvelle ou existante, choisie dans le sélecteur Google). | À faire |
| EX-SHT-003 | Chaque nouvel objet du flux doit ajouter une ligne dans les 5 minutes, sans toucher aux autres onglets ni aux colonnes ajoutées à la main à droite. | À faire |
| EX-SHT-004 | Un changement de statut sur un dossier déjà présent doit mettre à jour sa ligne, retrouvée par l'identifiant Atlas en première colonne. | À faire |
| EX-SHT-005 | « Tout réécrire » doit remplacer le contenu de l'onglet du flux par l'état actuel, après confirmation. | À faire |
| EX-SHT-006 | Les colonnes de données personnelles (téléphone, e-mail) doivent être décochées par défaut et signalées comme telles. | À faire |
| EX-SHT-007 | Si la feuille est supprimée ou que l'accès est retiré, le flux passe en erreur et son créateur est prévenu. | À faire |

### UC-SHT1 — Le responsable partage le suivi des ventes avec son associé

- **Scénario nominal :** 1. Il crée un flux « Dossiers gagnés et perdus » avec date, agent, bien, prix, motif. 2. Atlas crée la feuille et la remplit. 3. Il la partage dans Google avec son associé. 4. Chaque dossier gagné ou perdu ajoute une ligne.
- **Exigences :** EX-SHT-001 à 003, 006.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-SHT-01 | Atlas n'écrit que dans l'onglet de son flux et dans les colonnes qu'il a créées. | Envoi Sheets |
| R-SHT-02 | Le partage de la feuille est réglé dans Google par l'agence ; Atlas ne partage jamais la feuille. | Envoi Sheets |
| R-SHT-03 | Un flux s'arrête si son créateur quitte l'agence ; l'administrateur est invité à le reprendre avec son compte. | Socle |

## 6. Modèle de données

`integration_sheet_feed` : `org_id`, `connection_id`, `object_type`, `columns`, `spreadsheet_id`, `sheet_name`, `status`, `last_write_at`. Lignes suivies par `integration_external_ref` (SF-21).

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER |
|---|---|---|---|---|
| Créer, modifier, supprimer un flux | Oui | Oui | Non | Non |

## 8. API

Proposition : `GET`/`POST /api/v1/integrations/sheets/feeds`, `PUT`/`DELETE /api/v1/integrations/sheets/feeds/{id}`, `POST /api/v1/integrations/sheets/feeds/{id}/rewrite`.

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/integrations` | Carte Google Sheets | Relier, créer et suivre les flux |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Flux en erreur | Créateur du flux | In-app et e-mail | Non |

## 11. Conformité et sécurité

Une feuille partagée sort les données du contrôle d'Atlas : d'où EX-SHT-006 et l'avertissement à la création du flux, qui rappelle que l'agence répond de qui lit la feuille. Accès Google limité aux fichiers créés ou choisis (`drive.file`), comme SF-19.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-SHT-001 | EX-SHT-003 | Étant donné un flux « Nouveaux dossiers », quand un dossier est créé, alors une ligne est ajoutée et les colonnes ajoutées à la main restent intactes. | Sans test |
| CA-SHT-002 | EX-SHT-006 | Étant donné un nouveau flux, alors les colonnes téléphone et e-mail sont décochées. | Sans test |
| CA-SHT-003 | EX-SHT-007 | Étant donné une feuille supprimée, quand une ligne doit être écrite, alors le flux passe en erreur et son créateur est prévenu. | Sans test |

## 13. Indicateurs

Flux actifs par agence ; lignes écrites par semaine ; flux en erreur.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-SHT-01 | Proposer aussi Excel Online (Microsoft 365) ? | Proposition : après la vague C, selon la demande | — | À décider |
