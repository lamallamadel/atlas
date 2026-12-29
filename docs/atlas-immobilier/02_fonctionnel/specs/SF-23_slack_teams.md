# SF-23 Slack et Microsoft Teams : l'équipe est prévenue dans son canal habituel

> **Type** : TO-BE  
> **Statut** : Brouillon. Rien n'est livré. Vague C (juillet à septembre 2027, décalée le 2026-12-15, CH-018) ; Slack construit d'office (décision du 2026-12-15) ; Teams avec lui.  
> **Source de vérité** : Oui (alertes d'Atlas dans Slack et Teams)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-15, sur `master` au commit `cfae93f`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-15_socle_integrations.md` (connexion d'agence)  
- Notifications in-app existantes (`notification`)

## 1. En bref

Les équipes qui discutent dans Slack ou Teams ratent les alertes restées dans Atlas : un nouveau lead attend une heure avant d'être pris. Cette spec envoie les **événements importants dans un canal de l'équipe**, avec un bouton qui ouvre le dossier dans Atlas, et des **messages personnels** à l'agent concerné quand il a relié son compte. Pas de pilotage d'Atlas depuis Slack au lancement : on y est prévenu, on travaille dans Atlas.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Administrateur | `ADMIN` | Installe Atlas dans l'espace Slack ou Teams de l'agence, choisit les canaux et les événements |
| Membres | `PRO`, `MANAGER`, `ADMIN` | Lisent les alertes ; relient leur compte pour les messages personnels |

## 3. Périmètre

**Inclus :** installation de l'application Atlas dans Slack (OAuth) ou Teams ; alertes par canal ; messages personnels à l'agent assigné ; choix des événements.

**Exclu :** actions depuis Slack ou Teams (attribuer, répondre au client) : à rediscuter après la vague C ; conversations avec le client dans Slack ; WhatsApp reste dans Atlas.

## 4. Exigences et parcours

| ID | Exigence | État |
|---|---|---|
| EX-COL-001 | L'administrateur doit pouvoir installer Atlas dans l'espace Slack ou l'équipe Teams de l'agence. | À faire |
| EX-COL-002 | Il doit pouvoir associer des événements à un ou plusieurs canaux : nouveau lead, lead non pris en charge depuis 30 minutes, visite réservée en ligne, mandat signé, dossier gagné, avis client. | À faire |
| EX-COL-003 | Chaque alerte doit dire ce qui s'est passé, pour quel bien ou quel client (nom seul, sans téléphone ni e-mail), et porter un bouton « Ouvrir dans Atlas ». | À faire |
| EX-COL-004 | Un membre doit pouvoir relier son compte Slack ou Teams pour recevoir en message personnel les alertes qui le concernent (lead attribué, visite réservée sur son agenda). | À faire |
| EX-COL-005 | Le bouton « Ouvrir dans Atlas » doit demander la connexion à Atlas ; l'alerte ne donne accès à rien d'autre. | À faire |
| EX-COL-006 | Un canal supprimé ou dont Atlas a été retiré doit mettre l'association en erreur et prévenir l'administrateur. | À faire |
| EX-COL-007 | Les alertes d'un même type doivent être regroupées si plus de 10 arrivent en 5 minutes (import en masse). | À faire |

### UC-COL1 — Un nouveau lead arrive pendant une réunion

- **Scénario nominal :** 1. Un lead arrive du portail. 2. Le canal #leads reçoit « Nouveau lead : Appartement 3 pièces, Maârif, demande de Karim B. » avec « Ouvrir dans Atlas ». 3. L'agent attribué reçoit aussi un message personnel. 4. Personne ne l'a pris en 30 minutes : une relance part dans le canal.
- **Exigences :** EX-COL-002 à 004.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-COL-01 | Les alertes ne contiennent ni téléphone, ni e-mail, ni contenu de message du client. | Envoi Slack et Teams |
| R-COL-02 | Une alerte personnelle ne part qu'au membre concerné, vers le compte qu'il a lui-même relié. | Envoi Slack et Teams |
| R-COL-03 | Les alertes passent par la file des envois (ADR 0001) et respectent les limites de débit des éditeurs. | Socle |

## 6. Modèle de données

`integration_channel_route` : `org_id`, `connection_id`, `channel_id`, `channel_name`, `events`, `status`. Connexions personnelles Slack ou Teams des membres dans `integration_connection` (SF-15).

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER |
|---|---|---|---|---|
| Installer, régler les canaux | Oui | Non | Non | Non |
| Relier son compte pour les messages personnels | Oui | Oui | Oui | Non |

## 8. API

Proposition : `GET`/`POST`/`DELETE /api/v1/integrations/chat/routes`, `POST /api/v1/integrations/chat/routes/{id}/test`.

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/integrations` | Cartes Slack et Teams | Installer, associer événements et canaux, envoyer un essai, relier son compte |

## 10. Notifications

C'est l'objet de la spec (EX-COL-002, 004). En plus : association en erreur, à l'administrateur, in-app.

## 11. Conformité et sécurité

R-COL-01 limite les données personnelles envoyées à Slack ou Microsoft au nom du client et au bien. L'agence choisit les canaux et donc qui lit ; l'écran le rappelle. Le reste suit SF-15.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-COL-001 | EX-COL-003, R-COL-01 | Étant donné un nouveau lead avec téléphone et e-mail, alors l'alerte envoyée ne contient ni l'un ni l'autre. | Sans test |
| CA-COL-002 | EX-COL-004, R-COL-02 | Étant donné un lead attribué à un agent sans compte Slack relié, alors aucun message personnel ne part. | Sans test |
| CA-COL-003 | EX-COL-007 | Étant donné 50 dossiers importés en une minute, alors le canal reçoit une alerte groupée. | Sans test |

## 13. Indicateurs

Agences avec Slack ou Teams installé ; délai de prise en charge d'un lead avant et après ; alertes envoyées par semaine.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-COL-01 | Construire Slack d'office | Décidé | 2026-12-15 | Adel |
| D-COL-02 | Teams en même temps que Slack ? | Proposition : oui, mêmes événements (Teams est plus courant chez les agences sous Microsoft 365) | — | À décider |
| D-COL-03 | Délai avant la relance d'un lead non pris en charge | Proposition : 30 minutes, réglable par l'agence | — | À décider |
