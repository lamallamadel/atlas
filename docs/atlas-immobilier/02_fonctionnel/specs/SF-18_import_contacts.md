# SF-18 Import des contacts Google et Microsoft : retrouver ses clients dans Atlas sans les ressaisir

> **Type** : TO-BE  
> **Statut** : Brouillon. Rien n'est livré. Vague B (février 2027), décision du 2026-12-15.  
> **Source de vérité** : Oui (import des contacts d'un membre)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-15, sur `master` au commit `cfae93f`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-15_socle_integrations.md`  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-31_qualite_des_donnees.md` (contrôle des doublons et simulation, lot 1, janvier 2027)

## 1. En bref

Un agent qui arrive sur Atlas a déjà des centaines de contacts dans son téléphone, synchronisés avec Google ou Microsoft : acquéreurs, propriétaires, notaires. Il veut les retrouver dans Atlas sans les ressaisir, mais pas importer sa famille. Cette spec propose un **import choisi**, pas une synchronisation de tout le carnet : l'agent sélectionne des contacts ou un groupe (étiquette Google, dossier Outlook), Atlas les crée comme contacts de l'agence, puis garde à jour leur téléphone et leur e-mail tant que l'agent ne les a pas modifiés dans Atlas.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent, manager, administrateur | `PRO`, `MANAGER`, `ADMIN` | Relie ses contacts, choisit ce qu'il importe |
| Contact importé | aucun | Ses nom, téléphone et e-mail sont copiés dans Atlas |

## 3. Périmètre

**Inclus :** Google Contacts (People API) et contacts Outlook (Microsoft Graph) ; import par sélection ou par groupe ; contrôle des doublons ; mise à jour des téléphones et e-mails ; choix d'en faire un dossier.

**Exclu :** envoi des contacts Atlas vers le carnet du membre (à rediscuter) ; import des contacts partagés de toute l'entreprise (annuaire Google Workspace ou Entra) ; import de l'agenda d'anniversaires ou des notes du contact.

## 4. Exigences et parcours

| ID | Exigence | État |
|---|---|---|
| EX-CTC-001 | Un membre doit pouvoir relier ses contacts Google ou Microsoft, en lecture seule. | À faire |
| EX-CTC-002 | Atlas doit afficher la liste des contacts du membre, avec recherche et filtre par groupe, sans rien enregistrer avant le choix du membre. | À faire |
| EX-CTC-003 | Le membre doit pouvoir importer des contacts choisis un par un, ou tout un groupe. | À faire |
| EX-CTC-004 | Un contact dont le téléphone (au format international) ou l'e-mail existe déjà dans l'agence ne doit pas être créé une deuxième fois ; Atlas propose de compléter la fiche existante. | À faire |
| EX-CTC-005 | Pour chaque contact importé, le membre doit pouvoir créer un dossier (acquéreur, locataire ou propriétaire) dans le même écran. | À faire |
| EX-CTC-006 | Un groupe importé doit rester suivi : un nouveau contact ajouté au groupe chez l'éditeur est proposé à l'import, pas importé d'office. | À faire |
| EX-CTC-007 | Un changement de téléphone ou d'e-mail chez l'éditeur doit mettre à jour le contact Atlas, sauf si ce champ a été modifié dans Atlas depuis l'import. | À faire |
| EX-CTC-008 | Un contact supprimé chez l'éditeur ne doit pas être supprimé dans Atlas ; il n'est plus mis à jour. | À faire |
| EX-CTC-009 | Le consentement du contact à la prospection doit être « Non renseigné » après import, jamais « Donné ». | À faire |

### UC-CTC1 — Un agent importe ses clients

- **Déclencheur :** « Importer des contacts » sur la carte Google Contacts.
- **Scénario nominal :** 1. Atlas liste les contacts et les groupes. 2. L'agent coche le groupe « Clients 2026 » et trois contacts. 3. Atlas montre ce qui sera créé, ce qui complète une fiche existante et les doublons. 4. L'agent confirme ; les contacts sont créés ; il crée deux dossiers dans la foulée.
- **Variantes et erreurs :** contact sans téléphone ni e-mail : ignoré, avec « 2 contacts sans téléphone ni e-mail n'ont pas été importés ». Plus de 2 000 contacts choisis : import par lots avec la progression affichée.
- **Exigences :** EX-CTC-001 à 005, 009.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-CTC-01 | Rien n'est enregistré dans Atlas sans le choix du membre (application de R-INT-05). | Import des contacts |
| R-CTC-02 | Le contrôle des doublons est celui de SF-31 (R-QDD-01 à 03) : téléphone normalisé, puis e-mail. Au 2026-12-25, l'import CSV ne compare que le téléphone tel qu'il est saisi ; SF-31 lot 1 doit être livré avant cette spec. | Recherche de doublons commune (SF-31) |
| R-CTC-03 | Un contact importé appartient à l'agence ; il reste si le membre quitte l'agence ou déconnecte l'application (sauf effacement choisi, EX-INT-010). | Import des contacts |
| R-CTC-04 | L'import ne donne aucun consentement à la prospection ; il faut le recueillir comme pour un contact saisi à la main. | Consentements |

## 6. Modèle de données

Sur la fiche contact (`partie_prenante` ou équivalent du CRM) : `source` = `GOOGLE_CONTACTS` ou `MICROSOFT_CONTACTS`, `external_id`, `connection_id`, `external_updated_at`, et la liste des champs modifiés dans Atlas depuis l'import. Table `integration_contact_group` pour les groupes suivis.

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER | Visiteur |
|---|---|---|---|---|---|
| Relier ses contacts et importer | Oui | Oui | Oui | Non | Non |
| Voir les contacts importés | Selon les droits du CRM | Selon les droits du CRM | Selon les droits du CRM | Non | Non |

## 8. API

Proposition : `GET /api/v1/integrations/contacts/candidates?group=&q=`, `POST /api/v1/integrations/contacts/import` (liste d'identifiants ou groupe, réponse : créés, complétés, ignorés), `GET`/`DELETE /api/v1/integrations/contacts/groups`.

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/integrations` | Cartes Google Contacts et Contacts Outlook | Relier, ouvrir l'import |
| `/pro/contacts/import` (à créer, à côté de l'import CSV) | Choix des contacts | Rechercher, cocher, voir les doublons, importer, créer des dossiers |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Nouveaux contacts dans un groupe suivi | Le membre | In-app, au plus une fois par jour | Non |

## 11. Conformité et sécurité

Les contacts du membre sont des données de tiers : seuls ceux qu'il choisit sont gardés (R-CTC-01). Un contact importé n'a pas consenti à la prospection (R-CTC-04) ; il doit être informé de l'enregistrement de ses données par l'agence selon la loi 09-08, comme un contact saisi à la main. Le reste suit SF-15.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-CTC-001 | EX-CTC-002 | Étant donné un agent qui ouvre la liste de ses contacts puis la ferme, alors aucun contact n'a été créé. | Sans test |
| CA-CTC-002 | EX-CTC-004 | Étant donné un contact Atlas avec `+212600000000`, quand l'agent importe un contact Google avec `0600000000`, alors aucun doublon n'est créé et l'écran propose de compléter la fiche. | Sans test |
| CA-CTC-003 | EX-CTC-007 | Étant donné un téléphone modifié dans Atlas après l'import, quand il change chez Google, alors la valeur d'Atlas est gardée. | Sans test |
| CA-CTC-004 | EX-CTC-009 | Étant donné un contact importé, alors son consentement à la prospection est « Non renseigné ». | Sans test |

## 13. Indicateurs

Contacts importés par membre la première semaine ; part des contacts importés qui ont ensuite un dossier.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-CTC-01 | Import choisi ou synchronisation de tout le carnet ? | Proposition : import choisi, groupes suivis (EX-CTC-003, 006) | — | À décider |
| D-CTC-02 | Écrire les contacts Atlas dans le carnet du membre ? | Proposition : non au lancement | — | À décider |
