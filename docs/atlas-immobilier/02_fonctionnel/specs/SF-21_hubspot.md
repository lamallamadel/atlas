# SF-21 HubSpot : reprendre ses contacts à l'arrivée, puis continuer d'alimenter HubSpot

> **Type** : TO-BE  
> **Statut** : Brouillon. Rien n'est livré. Vague C (juillet à septembre 2027, décalée le 2026-12-15, CH-018). Import puis envoi des nouveaux leads au fil de l'eau, décidé par Adel le 2026-12-15.  
> **Source de vérité** : Oui (import depuis HubSpot et envoi vers HubSpot)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-15, sur `master` au commit `cfae93f`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-15_socle_integrations.md` (connexion d'agence)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-18_import_contacts.md` (contrôle des doublons)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-31_qualite_des_donnees.md` (doublons, simulation, domaines de messagerie personnelle : EX-QDD-040 à 042)

## 1. En bref

Certaines agences, souvent les réseaux et les promoteurs, suivent déjà leurs prospects dans HubSpot, ou y gardent leur marketing. Deux besoins : **à l'arrivée sur Atlas**, reprendre contacts et affaires sans tout ressaisir ; **ensuite**, garder HubSpot à jour pour le marketing, en y envoyant les nouveaux leads d'Atlas et leur avancement. Atlas reste l'outil de travail : l'envoi va d'Atlas vers HubSpot, sans retour (deux CRM qui s'écrasent mutuellement créent doublons et conflits).

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Administrateur d'agence | `ADMIN` | Relie le compte HubSpot de l'agence, lance l'import, règle l'envoi |
| Manager | `MANAGER` | Voit l'état de l'envoi |
| HubSpot | aucun | Reçoit contacts, affaires et activités |

## 3. Périmètre

**Inclus :** connexion OAuth du compte HubSpot de l'agence ; import unique des contacts, des entreprises et des affaires choisis, avec leurs notes ; correspondance des étapes d'affaires avec les statuts Atlas ; envoi continu des nouveaux dossiers, de leurs changements de statut et des rendez-vous.

**Exclu :** retour des modifications de HubSpot vers Atlas après l'import ; listes et campagnes marketing (restent dans HubSpot) ; tickets du service client HubSpot.

## 4. Exigences et parcours

| ID | Exigence | État |
|---|---|---|
| EX-HUB-001 | L'administrateur doit pouvoir relier le compte HubSpot de l'agence (connexion d'agence, SF-15). | À faire |
| EX-HUB-002 | Avant l'import, Atlas doit montrer le nombre de contacts, d'entreprises et d'affaires, et laisser filtrer par propriétaire, par liste ou par date de création. | À faire |
| EX-HUB-003 | L'administrateur doit associer chaque étape d'affaire HubSpot à un statut de dossier Atlas, et chaque propriétaire HubSpot à un membre Atlas ; un propriétaire sans membre donne des dossiers non attribués. | À faire |
| EX-HUB-004 | L'import doit créer un dossier par affaire (avec son contact principal) et un contact par contact HubSpot sans affaire, sans doublon avec l'agence (téléphone, puis e-mail). | À faire |
| EX-HUB-005 | L'import doit reprendre les notes et la date de dernière activité ; il ne reprend pas les e-mails ni les fichiers. | À faire |
| EX-HUB-006 | Un rapport d'import doit lister ce qui a été créé, fusionné et ignoré, avec la raison ; il doit pouvoir être téléchargé. | À faire |
| EX-HUB-007 | Après l'import, chaque nouveau dossier Atlas doit créer ou compléter un contact HubSpot et, si l'administrateur l'a choisi, une affaire. | À faire |
| EX-HUB-008 | Un changement de statut du dossier doit faire avancer l'affaire HubSpot selon la correspondance de EX-HUB-003 ; un rendez-vous doit s'ajouter en activité. | À faire |
| EX-HUB-009 | Seuls les contacts dont le consentement est donné, ou dont la finalité le permet selon le réglage de l'administrateur, doivent être envoyés à HubSpot. | À faire |
| EX-HUB-010 | Un envoi en échec doit être retenté par la file des envois (ADR 0001) puis listé dans l'état de l'envoi, avec « Renvoyer ». | À faire |

### UC-HUB1 — Une agence migre de HubSpot

- **Déclencheur :** l'administrateur choisit « Importer depuis HubSpot ».
- **Scénario nominal :** 1. Il relie HubSpot. 2. Il filtre les affaires ouvertes et des 12 derniers mois. 3. Il associe étapes et propriétaires. 4. L'import tourne en arrière-plan ; le rapport arrive par e-mail et dans l'écran.
- **Variantes et erreurs :** propriétaire HubSpot sans membre Atlas : dossiers non attribués, signalés dans le rapport. Plus de 10 000 objets : import par lots, avec la progression.
- **Exigences :** EX-HUB-001 à 006.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-HUB-01 | L'envoi va d'Atlas vers HubSpot seulement ; une modification faite dans HubSpot n'est jamais reprise. | Envoi HubSpot |
| R-HUB-02 | Un contact HubSpot existant (même e-mail) est complété, pas dupliqué ; Atlas n'efface jamais un champ HubSpot. | Envoi HubSpot |
| R-HUB-03 | L'import peut être relancé ; un objet déjà importé (identifiant HubSpot connu) n'est pas recréé. | Import |
| R-HUB-04 | L'envoi part par la file commune et respecte les limites de débit de HubSpot (R-INT-08). | Socle |

## 6. Modèle de données

`integration_external_ref` (objet Atlas, éditeur, identifiant externe, date du dernier envoi) commun à HubSpot, Sheets et Notion ; `integration_mapping` (étapes, propriétaires, choix d'envoi) par agence ; `integration_import_run` (rapport d'import).

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER |
|---|---|---|---|---|
| Relier HubSpot, importer, régler l'envoi | Oui | Non | Non | Non |
| Voir l'état de l'envoi et les rapports | Oui | Oui | Non | Non |

## 8. API

Proposition : `POST /api/v1/integrations/hubspot/import/preview`, `POST /api/v1/integrations/hubspot/import`, `GET /api/v1/integrations/hubspot/import/{id}`, `GET`/`PUT /api/v1/integrations/hubspot/mapping`, `GET /api/v1/integrations/hubspot/push/failures`, `POST /api/v1/integrations/hubspot/push/{refId}/retry` (`ADMIN`).

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/integrations` onglet Agence | Carte HubSpot | Relier, importer, régler l'envoi, voir les échecs |
| Assistant d'import (à créer) | Filtres, correspondances, aperçu, rapport | Migrer |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Import terminé | L'administrateur qui l'a lancé | In-app et e-mail | Non |
| Envois en échec depuis 24 h | Les `ADMIN` | In-app | Non |

## 11. Conformité et sécurité

Envoyer des données de clients à HubSpot est un transfert vers un sous-traitant de l'agence, hors du Maroc : l'agence en est responsable et doit le déclarer ; Atlas l'indique à la connexion et dans ses conditions (juriste, J2). EX-HUB-009 limite l'envoi aux contacts dont la base légale le permet. Le reste suit SF-15.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-HUB-001 | EX-HUB-004 | Étant donné un contact HubSpot dont le téléphone existe dans Atlas, quand l'import tourne, alors il est fusionné et compté « fusionné » au rapport. | Sans test |
| CA-HUB-002 | R-HUB-03 | Étant donné un import relancé, alors aucun objet déjà importé n'est recréé. | Sans test |
| CA-HUB-003 | EX-HUB-007 | Étant donné l'envoi activé, quand un dossier est créé dans Atlas, alors un contact HubSpot est créé ou complété. | Sans test |
| CA-HUB-004 | R-HUB-01 | Étant donné un contact modifié dans HubSpot après l'import, alors le dossier Atlas ne change pas. | Sans test |
| CA-HUB-005 | EX-HUB-009 | Étant donné un contact sans consentement et le réglage « Consentement requis », alors il n'est pas envoyé. | Sans test |

## 13. Indicateurs

Agences ayant importé depuis HubSpot ; objets importés ; envois par jour et taux d'échec.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-HUB-01 | Import puis envoi au fil de l'eau | Décidé | 2026-12-15 | Adel |
| D-HUB-02 | Créer aussi une affaire HubSpot pour chaque dossier, ou seulement le contact ? | Proposition : au choix de l'agence, contact seul par défaut | — | À décider |
| D-HUB-03 | Publier l'application sur la place de marché HubSpot (revue de l'éditeur, trois installations actives demandées) ? | Proposition : après les trois premières agences | — | À décider |
