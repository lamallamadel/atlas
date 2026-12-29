# SF-18 Import des contacts Google et Microsoft : retrouver ses clients dans Atlas sans les ressaisir

> **Type** : TO-BE  
> **Statut** : Livré (9/9), le 2026-12-29 (lot 3 du plan d'implémentation), coupé par défaut (`atlas.contacts.enabled=false`). Rien n'est essayé contre les vrais Google et Microsoft : leurs clients OAuth ne sont pas encore créés.  
> **Source de vérité** : Oui (import des contacts d'un membre)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-29, sur la branche `feat/sf18-import-contacts` (base `master` `bd64560`)  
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
| EX-CTC-001 | Un membre doit pouvoir relier ses contacts Google ou Microsoft, en lecture seule. | Fait |
| EX-CTC-002 | Atlas doit afficher la liste des contacts du membre, avec recherche et filtre par groupe, sans rien enregistrer avant le choix du membre. | Fait |
| EX-CTC-003 | Le membre doit pouvoir importer des contacts choisis un par un, ou tout un groupe. | Fait |
| EX-CTC-004 | Un contact dont le téléphone (au format international) ou l'e-mail existe déjà dans l'agence ne doit pas être créé une deuxième fois ; Atlas propose de compléter la fiche existante. | Fait |
| EX-CTC-005 | Pour chaque contact importé, le membre doit pouvoir créer un dossier (acquéreur, locataire ou propriétaire) dans le même écran. | Fait |
| EX-CTC-006 | Un groupe importé doit rester suivi : un nouveau contact ajouté au groupe chez l'éditeur est proposé à l'import, pas importé d'office. | Fait |
| EX-CTC-007 | Un changement de téléphone ou d'e-mail chez l'éditeur doit mettre à jour le contact Atlas, sauf si ce champ a été modifié dans Atlas depuis l'import. | Fait |
| EX-CTC-008 | Un contact supprimé chez l'éditeur ne doit pas être supprimé dans Atlas ; il n'est plus mis à jour. | Fait |
| EX-CTC-009 | Le consentement du contact à la prospection doit être « Non renseigné » après import, jamais « Donné ». | Fait |

### UC-CTC1 — Un agent importe ses clients

- **Déclencheur :** « Importer des contacts » sur la carte Google Contacts.
- **Scénario nominal :** 1. Atlas liste les contacts et les groupes. 2. L'agent coche le groupe « Clients 2026 » et trois contacts. 3. Atlas montre ce qui sera créé, ce qui complète une fiche existante et les doublons. 4. L'agent confirme ; les contacts sont créés ; il crée deux dossiers dans la foulée.
- **Variantes et erreurs :** contact sans téléphone ni e-mail : ignoré, avec « 2 contacts sans téléphone ni e-mail n'ont pas été importés ». Plus de 2 000 contacts choisis : import par lots avec la progression affichée.
- **Exigences :** EX-CTC-001 à 005, 009.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-CTC-01 | Rien n'est enregistré dans Atlas sans le choix du membre (application de R-INT-05). | Import des contacts |
| R-CTC-02 | Le contrôle des doublons est celui de SF-31 (R-QDD-01 à 03) : téléphone au format international, puis e-mail. Une personne connue sous un autre nom n'est pas créée une deuxième fois : par défaut la fiche est complétée, l'agent peut l'ignorer ou créer quand même. Pour un agent limité à ses dossiers, une fiche d'un collègue qu'il ne voit pas bloque la création sans être nommée. | `listingimport/AppContactImportService` |
| R-CTC-03 | Un contact importé appartient à l'agence ; il reste si le membre quitte l'agence ou déconnecte l'application (sauf effacement choisi, EX-INT-010). | Import des contacts |
| R-CTC-04 | L'import ne donne aucun consentement à la prospection ; il faut le recueillir comme pour un contact saisi à la main. | Consentements |

## 6. Modèle de données

Migration `V262__Contacts_from_google_and_outlook.sql` :

- `contact.source` = `GOOGLE_CONTACTS` ou `MICROSOFT_CONTACTS` pour une fiche créée par cet import ; `contact.import_job_id` comme les imports de fichier (origine « importé de Contacts Google · compte », annulation 14 jours).
- `integration_contact_link` : une ligne par contact suivi et par compte relié (`connection_id`, `external_id`, `contact_id`, `created_contact`, `external_updated_at`, `removed_at`). `synced_phone` et `synced_email` gardent les dernières valeurs lues chez l'éditeur : un champ de la fiche qui n'est plus égal à cette valeur a été modifié dans Atlas et n'est plus mis à jour (EX-CTC-007), sans liste de champs à tenir à chaque écriture.
- `integration_contact_group` : groupe suivi (`last_notified_at` pour un avis au plus par jour).
- `integration_contact_member` : identifiants chez l'éditeur des membres d'un groupe suivi, `SEEN`, `PROPOSED` ou `DISMISSED` ; ni nom ni coordonnées tant que le membre ne l'a pas importé (R-CTC-01).

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER | Visiteur |
|---|---|---|---|---|---|
| Relier ses contacts et importer | Oui | Oui | Oui | Non | Non |
| Voir les contacts importés | Selon les droits du CRM | Selon les droits du CRM | Selon les droits du CRM | Non | Non |

## 8. API

Connexion par le socle : `POST /api/v1/integrations/contacts/google|microsoft/connect` (lecture seule : `contacts.readonly` chez Google, `Contacts.Read` chez Microsoft). Puis, `ADMIN` et membres (`PRO`), sur les seules connexions du membre (404 pour celle d'un autre) :

- `GET /api/v1/integrations/contacts/connections` : carnets reliés.
- `GET /api/v1/integrations/contacts/{connectionId}/candidates?q=&group=` : le carnet lu chez l'éditeur (10 000 contacts au plus), avec l'état de chaque contact ; rien n'est enregistré.
- `POST /api/v1/integrations/contacts/{connectionId}/import` `{ids, follow, modes, simulate}` : simulation ou import (2 000 contacts au plus par appel, l'écran envoie par lots) ; `modes` = `COMPLETE` (défaut), `IGNORE` ou `CREATE` pour une personne déjà connue ; `follow` = groupes à suivre. Réponse : créés, complétés, ignorés, déjà importés, sans coordonnées, une ligne par contact.
- `POST /api/v1/integrations/contacts/{connectionId}/proposals/dismiss` `{ids}` : écarter des contacts proposés.
- `GET /api/v1/integrations/contacts/groups`, `DELETE /api/v1/integrations/contacts/groups/{id}` : groupes suivis.
- `POST /api/v1/integrations/contacts/dossiers` `{contactId, kind}` : dossier `BUYER` (acquéreur), `TENANT` (locataire), `SELLER` ou `LANDLORD` (mandat de vente ou de location), le contact en personne principale.

Le carnet est relu toutes les 6 heures (`atlas.contacts.sync-cron`), juste après la connexion et sur « Synchroniser ».

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/integrations` | Cartes Contacts Google et Contacts Outlook | Relier, « Importer des contacts » |
| `/pro/contacts/import?connexion=` | `pages/contacts/contacts-app-import.component.ts` ; lien « Depuis Google ou Outlook » de l'onglet Contacts | Rechercher, filtrer par groupe, cocher des contacts ou un groupe (suivi ensuite), vérifier, choisir pour chaque personne connue, importer par lots, créer un dossier ; voir et écarter les nouveaux venus des groupes suivis, ne plus suivre un groupe |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Nouveaux contacts dans un groupe suivi | Le membre | In-app, au plus une fois par jour, lien vers `/pro/contacts/import` | Non |
| Déconnexion « Les effacer aussi » (EX-INT-010) | — | — | Archive les fiches créées par ce compte sans dossier actif ; rien n'est effacé |

## 11. Conformité et sécurité

Les contacts du membre sont des données de tiers : seuls ceux qu'il choisit sont gardés (R-CTC-01). Un contact importé n'a pas consenti à la prospection (R-CTC-04) ; il doit être informé de l'enregistrement de ses données par l'agence selon la loi 09-08, comme un contact saisi à la main. Le reste suit SF-15.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-CTC-001 | EX-CTC-002 | Étant donné un agent qui ouvre la liste de ses contacts puis la ferme, alors aucun contact n'a été créé. | `AppContactsBackendE2ETest.readingTheBookSavesNothing` |
| CA-CTC-002 | EX-CTC-004 | Étant donné un contact Atlas avec `+212600000000`, quand l'agent importe un contact Google avec `0600000000`, alors aucun doublon n'est créé et l'écran propose de compléter la fiche. | `AppContactsBackendE2ETest.importCreatesCompletesAndNeverDuplicates` |
| CA-CTC-003 | EX-CTC-007 | Étant donné un téléphone modifié dans Atlas après l'import, quand il change chez Google, alors la valeur d'Atlas est gardée. | `AppContactsBackendE2ETest.phoneAndEmailFollowGoogleUnlessChangedInAtlas` |
| CA-CTC-004 | EX-CTC-009 | Étant donné un contact importé, alors son consentement à la prospection est « Non renseigné ». | `AppContactsBackendE2ETest.importCreatesCompletesAndNeverDuplicates` |

## 13. Indicateurs

Contacts importés par membre la première semaine ; part des contacts importés qui ont ensuite un dossier.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-CTC-01 | Import choisi ou synchronisation de tout le carnet ? | Proposition, codée : import choisi, groupes suivis (EX-CTC-003, 006) | — | À décider |
| D-CTC-02 | Écrire les contacts Atlas dans le carnet du membre ? | Proposition, codée : non au lancement (lecture seule) | — | À décider |
| D-CTC-03 | Qui importe ses contacts ? L'import de fichier est réservé au responsable (SF-03, D7). | Proposition, codée : tout membre importe son propre carnet (§ 7) ; l'annulation dans « Imports récents » reste au responsable et à l'administrateur | — | À décider |
| D-CTC-04 | Déclarer l'accord pour tout le lot, comme l'import guidé ? | Proposition, codée : non, l'accord reste « Non renseigné » (EX-CTC-009, R-CTC-04) | — | À décider |
| D-CTC-05 | Une personne connue sous un autre nom : compléter par défaut, ou créer comme l'import de fichier ? | Proposition, codée : compléter par défaut, l'agent choisit (EX-CTC-004) | — | À décider |
| D-CTC-06 | Déconnecter avec « Les effacer aussi » : que devient ce que le compte a importé ? | Proposition, codée : archiver les fiches qu'il a créées et qui n'ont aucun dossier actif ; les fiches complétées restent | — | À décider |
