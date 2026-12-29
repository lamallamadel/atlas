# SF-31 Qualité des données : un import qu'on voit avant d'écrire, des doublons reconnus, une suppression rattrapable et une preuve de consentement fidèle

> **Type** : TO-BE  
> **Statut** : Lot 1 codé le 2026-12-28 (état exigence par exigence au § 4.6) ; lots 2 et 3 à faire. Rédigé le 2026-12-25 à la demande d'Adel, à partir de sa migration de Twenty vers HubSpot. Décisions du même jour au § 14 : lot 1 en premier, une seule spec, corbeille de 14 jours. Le lancement de mars 2027 n'est plus une date (décision du 2026-12-26).  
> **Source de vérité** : Oui (simulation et bilan des imports, doublons de personnes et fusion de dossiers, corbeille, preuve de consentement de toutes les entrées, domaines de messagerie personnelle)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-28, sur la branche du lot 1 (partie de `master` au commit `7e4a205`)  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-05_publication_annonces.md` (import d'annonces, EX-ANN-005)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-12_api_publique_portail_client.md` et `SF-20_api_publique_zapier_make.md` (preuve de consentement de l'API, rattachement d'un lead à un dossier ouvert)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-17_email_gmail_outlook.md` (adresses et domaines privés, EX-MEL-007)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-18_import_contacts.md` (reprend le contrôle des doublons et la simulation du lot 1)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-21_hubspot.md` (envoi vers HubSpot et import depuis HubSpot)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-26_console_plateforme.md` (liste des domaines, agences en double)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-27_amelioration_ia.md` (renvoyait la corbeille et les doublons par objet à une spec produit à part)
- Effort détaillé, risques et calendrier fin : document de pilotage, hors dépôt

## 1. En bref

Une agence qui arrive sur Atlas commence par importer ses fichiers. Aujourd'hui, l'import de leads n'a pas d'aperçu, aucun import ne dit ce qu'il va créer avant d'écrire, un même client saisi en `06…` et en `+212…` donne deux dossiers, une suppression est définitive et le portail en arabe enregistre la preuve de consentement en français. SF-31 corrige ces points : simulation de chaque import, téléphone normalisé et e-mail comparés partout, fusion de deux dossiers, corbeille de 14 jours, preuve fidèle à ce que la personne a lu.

Lot 1 avant le lancement de mars 2027 (doublons de base, import simulé, preuve de consentement, messages de suppression) ; lots 2 et 3 après (corbeille, fusion, annulation d'un import, domaines personnels avec SF-21).

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent | `AGENT` (`PRO`) | Simule et lance un import d'annonces, voit les doublons à la création d'un dossier ; les imports de contacts, sociétés, leads et dossiers sont au responsable (SF-03, EX-CRM-046) |
| Manager | `MANAGER` | Revoit la liste « Doublons possibles », fusionne deux dossiers |
| Administrateur d'agence | `ADMIN` | Tout ce qui précède, corbeille, effacement 09-08 ; le responsable (`MANAGER`) annule aussi un import (SF-03, Q1) |
| Visiteur du portail ou de la vitrine | — | Coche la case de consentement dans sa langue |
| Équipe Atlas | `SUPER_ADMIN` | Tient la liste des domaines de messagerie personnelle, voit les agences en double |

## 3. Périmètre

**Inclus :** imports Excel et CSV d'annonces, de propriétaires et de leads ; doublons de personnes (dossier et parties prenantes) et fusion de deux dossiers ; corbeille des dossiers et des annonces ; textes des confirmations de suppression ; preuve de consentement de toutes les entrées ; liste des domaines de messagerie personnelle pour SF-17 et SF-21.  
**Exclu :** doublons d'annonces (`brain/dupli`, SF-05 EX-ANN-003) ; l'objet « contact » séparé du dossier, décidé depuis par l'ADR 0015 (Q-QDD-01) ; suppression en masse.

## 4. Exigences et parcours

### 4.1 Import

| ID | Exigence | Lot |
|---|---|---|
| EX-QDD-001 | Avant toute écriture, chaque import (annonces, propriétaires, leads) doit proposer une simulation qui passe chaque ligne par les mêmes contrôles que l'import réel et affiche combien de fiches seront créées, complétées, ignorées et refusées, avec la raison ligne par ligne. | 1 |
| EX-QDD-002 | L'import de leads doit suivre le parcours de l'import d'annonces : Excel ou CSV, correspondance des colonnes proposée, en-têtes français reconnus. | 1 |
| EX-QDD-003 | Face à un doublon, le choix par défaut doit être « Compléter » : seuls les champs vides de la fiche existante sont remplis. « Remplacer » reste possible, mais une cellule vide du fichier n'efface jamais une valeur. | 1 |
| EX-QDD-004 | Un classeur de plusieurs feuilles, une feuille vide ou un fichier illisible doit être signalé avant la simulation ; l'agent choisit la feuille. Rien n'est ignoré sans le dire. | 1 |
| EX-QDD-005 | Le bilan final doit reprendre les quatre compteurs de la simulation, séparés, et se télécharger en CSV avec la raison de chaque ligne. | 1 |
| EX-QDD-006 | L'administrateur doit pouvoir annuler un import pendant 14 jours : les fiches créées par cet import et non modifiées depuis passent en corbeille. *Décidé par Adel le 2026-12-28 et codé par l'import guidé de SF-03 (EX-CRM-045) : le responsable ou l'administrateur annule ; ce qui a été créé est archivé en attendant la corbeille, et passera à la corbeille avec le lot 2 (SF-03 § 14, Q1 et Q2).* | 3 |

### 4.2 Doublons et fusion

| ID | Exigence | Lot |
|---|---|---|
| EX-QDD-010 | Atlas doit enregistrer et comparer les téléphones au format international (R-QDD-01), partout où un numéro entre : saisie, imports, formulaires publics, API, WhatsApp. | 1 |
| EX-QDD-011 | La recherche de doublons doit comparer le téléphone normalisé, puis l'e-mail sans majuscules ni espaces, sur le dossier et ses parties prenantes. | 1 |
| EX-QDD-012 | À la création d'un dossier, l'agent doit voir les dossiers ouverts de même téléphone ou de même e-mail avant d'enregistrer, et pouvoir ouvrir l'existant. | 1 |
| EX-QDD-013 | L'import d'annonces doit proposer le propriétaire déjà connu (même téléphone ou e-mail) au lieu de lui créer une fiche de plus ; il ne le rattache que si l'agent coche la ligne dans la simulation, comme le veut EX-CRM-003 (SF-03). Un propriétaire répété dans le fichier n'a qu'une fiche. | 1 |
| EX-QDD-014 | Les numéros déjà en base doivent être normalisés une fois ; ceux qu'Atlas ne sait pas lire restent tels quels et sont listés pour l'administrateur. | 1 |
| EX-QDD-015 | Un manager doit disposer d'une liste « Doublons possibles » : même téléphone, même e-mail, ou nom très proche. Il fusionne ou marque « Pas un doublon ». | 2 |
| EX-QDD-016 | Un manager ou un administrateur doit pouvoir fusionner deux dossiers : il choisit la fiche gardée et, champ par champ, la valeur en cas de conflit. Parties prenantes, activités, messages, rendez-vous, documents et consentements passent sur la fiche gardée ; l'autre va en corbeille. | 2 |
| EX-QDD-017 | La console plateforme doit signaler les demandes d'agence qui ressemblent à une agence existante (nom proche, même domaine de site ou d'e-mail professionnel). | 3 |

### 4.3 Suppression et corbeille

| ID | Exigence | Lot |
|---|---|---|
| EX-QDD-020 | Chaque confirmation de suppression doit dire ce qui disparaît et ce qui reste, par exemple « Supprimer ce filtre enregistré ? Les dossiers ne sont pas touchés. » Le mot « preset » disparaît de l'interface. | 1 |
| EX-QDD-021 | Un dossier ou une annonce supprimé doit aller en corbeille pendant 14 jours, invisible partout : listes, recherche, tableau de bord, portail, flux Mubawab et Avito, API publique, assistant IA, connexion MCP. *Pour le dossier : fait autrement le 2026-12-27, il est archivé sans limite de durée et rien n'est effacé.* | 2 |
| EX-QDD-022 | L'administrateur doit avoir un écran Corbeille : qui a supprimé, quand, date d'effacement, « Restaurer », « Effacer maintenant ». | 2 |
| EX-QDD-023 | Au bout de 14 jours, Atlas doit effacer définitivement l'élément, ses activités et son index de recherche ; le journal d'audit garde l'événement sans les données personnelles. | 2 |
| EX-QDD-024 | Une demande d'effacement d'une personne au titre de la loi 09-08 doit effacer tout de suite, sans corbeille. | 2 |

### 4.4 Preuve de consentement

| ID | Exigence | Lot |
|---|---|---|
| EX-QDD-030 | Le texte enregistré doit être celui que la personne a vu, dans la langue affichée (français ou arabe), avec sa version et sa langue. | 1 |
| EX-QDD-031 | La page du lien de confirmation doit enregistrer le texte et la version affichés, en plus de la date et de l'adresse IP déjà gardées. | 1 |
| EX-QDD-032 | Un import ne doit créer aucun consentement : la fiche affiche « Non renseigné » et l'origine de la donnée (import, nom du fichier, date, qui a importé). | 1 |
| EX-QDD-033 | La fiche dossier doit montrer la preuve de chaque consentement : texte, version, langue, canal, date, source et auteur. | 1 |
| EX-QDD-034 | Une fusion doit garder les consentements et les historiques des deux dossiers. | 2 |

### 4.5 Domaines de messagerie personnelle

| ID | Exigence | Lot |
|---|---|---|
| EX-QDD-040 | Atlas doit tenir une liste de domaines de messagerie personnelle (par exemple `gmail.com`, `hotmail.com`, `outlook.com`, `live.fr`, `yahoo.fr`, `menara.ma`, `iam.ma`, `inwi.ma`), modifiable dans la console plateforme. | 3 |
| EX-QDD-041 | Dans l'envoi vers HubSpot (SF-21), un contact à domaine personnel ne doit être associé à aucune entreprise ; à la connexion, Atlas conseille de couper la création automatique d'entreprises chez HubSpot. | 3 |
| EX-QDD-042 | Dans l'import depuis HubSpot, une entreprise dont le domaine est personnel ne doit rien créer dans Atlas et doit être comptée « ignorée » au rapport. | 3 |

### 4.6 État du lot 1 (2026-12-28)

Sur les 17 exigences du lot 1 : **16 faites, 1 partielle**. Les personnes sont depuis l'ADR 0015 sur `contact` et `lead`, plus sur le dossier : la normalisation et les doublons s'y appliquent.

| ID | État | Preuve et précision |
|---|---|---|
| EX-QDD-001 | Fait | `POST /api/v1/annonces/import/simulate`, `/api/v1/leads/import/simulate`, `/api/v1/contacts/import/simulate` : mêmes contrôles que l'import (`listingimport/ImportRun`), rien n'est écrit ; l'écran simule avant d'importer (`components/listing-import-dialog`). L'import de contacts, venu après la spec, suit le même parcours. |
| EX-QDD-002 | Fait | `listingimport/LeadFileImportService`, `LeadImportField` (en-têtes français reconnus : Nom, Prénom, Téléphone, E-mail, Origine, Notes) ; bouton « Importer » de la liste des dossiers. L'ancien import CSV à en-têtes fixes reste pour les appels existants, sans effacer une valeur par une cellule vide. |
| EX-QDD-003 | Fait | `DuplicateMode` : Compléter par défaut, Ignorer, Remplacer réservé à l'administrateur (Q-QDD-03, décidé) ; une cellule vide n'efface jamais. Une annonce publiée n'est que complétée, jamais remplacée. |
| EX-QDD-004 | Fait | `ImportFileReader.read(…, sheet)` : liste des feuilles, feuille vide signalée et refusée, choix à l'écran ; fichier illisible : « Ce fichier ne peut pas être lu. Enregistrez-le en .xlsx ou en .csv. » |
| EX-QDD-005 | Fait | `ImportReport` : quatre compteurs, sort et raison de chaque ligne, téléchargement CSV (`reportCsv`) ; `import_job` garde feuille et compteurs (V249). |
| EX-QDD-010 | Fait | `owner/PhoneNumbers.canonical`, appelé par `ContactEntity.setPhone` et `LeadEntity.setPhone` : saisie, imports, portail, vitrine, API, WhatsApp passent tous par là. Un numéro illisible est gardé tel quel. |
| EX-QDD-011 | Fait | `DossierService.checkForDuplicates(phone, email, excludeId)` : téléphone sous toutes ses écritures, puis e-mail sans majuscules ni espaces, sur le client principal et les parties prenantes, dans l'agence seulement. |
| EX-QDD-012 | Fait | Fenêtre de création : téléphone et nouvel e-mail vérifiés à la sortie du champ, lien « Ouvrir le dossier n° … ». La fiche dossier signale aussi les autres dossiers ouverts de même téléphone ou e-mail, quelle que soit l'entrée (portail, API, import, WhatsApp). |
| EX-QDD-013 | Fait | Avec l'ADR 0015, la personne est le contact et chaque annonce garde son dossier de mandat. Un propriétaire déjà vu dans le fichier reprend la fiche de la première ligne. Un propriétaire déjà connu de l'agence (même téléphone ou e-mail, sans nom contraire, fiche non confidentielle) est listé par la simulation (`ownerProposals`) sans être compté ; l'agent coche les lignes à rattacher, rien n'est coché d'office. L'import ne rattache (`EntrustedPropertyService.linkImported`) que les lignes cochées pour la fiche proposée, et crée un nouveau propriétaire pour les autres (Q-QDD-08). |
| EX-QDD-014 | Fait | Migration PostgreSQL V250 (règle R-QDD-01, ancienne valeur gardée dans `normalized_phone`) ; liste « numéros illisibles » pour l'administrateur (`GET /api/v1/contacts/unreadable-phones`, page Contacts). Les bases H2 de développement ne sont pas migrées. |
| EX-QDD-020 | Partiel | Messages réécrits : filtre enregistré, requête, tâche, note, document, photo, rendez-vous, modèles WhatsApp, de contrat et de circuit, conversation de l'assistant, envoi programmé ; « preset » ne paraît plus à l'écran. D'autres suppressions peuvent encore avoir un message court : à revoir écran par écran. |
| EX-QDD-030 | Fait | `service/ConsentProof` : texte, version et langue posés par le serveur pour le portail et la vitrine (français ou arabe selon `language`), les programmes neufs, la réservation de visite, l'espace client, l'API (version et langue facultatives) et l'agent. Le texte arabe reste à faire relire (Q-QDD-06). |
| EX-QDD-031 | Fait | La page du lien affiche le texte que donne le serveur (`consentText`, version `CLIENT_LINK_V1`) et la réponse enregistre ce même texte. |
| EX-QDD-032 | Fait | Aucun champ d'import ne porte de consentement ; `contact.import_job_id` et `lead.import_job_id` (V249) ; « Importé du fichier …, le …, par … » sur la fiche dossier et la fiche contact (`GET …/import-origin`), les accords manquants restent « non renseigné ». |
| EX-QDD-033 | Fait | Historique des accords de la fiche dossier et accords de la fiche contact : texte lu, version, langue, canal, date, source et auteur. Une modification ne réécrit plus la preuve (R-QDD-09, `ConsentProof.FROZEN_KEYS`). |

Pas fait dans ce lot : la notification « Import terminé avec des lignes refusées » (§ 10) ; l'import étant immédiat, son auteur lit le bilan à l'écran.

### UC-QDD1 — Une agence importe son fichier de clients

- **Déclencheur :** l'agent dépose un fichier Excel de leads.
- **Préconditions :** agent ou administrateur de l'agence.
- **Scénario nominal :** 1. Atlas lit le classeur, demande la feuille s'il y en a plusieurs et propose la correspondance des colonnes. 2. L'agent lance la simulation. 3. Atlas annonce, par exemple, « 412 seront créés, 37 complétés, 5 ignorés, 3 refusés », avec la raison de chaque ligne. 4. L'agent confirme ; le bilan reprend les quatre compteurs et se télécharge.
- **Variantes et erreurs :** fichier illisible : « Ce fichier ne peut pas être lu. Enregistrez-le en .xlsx ou en .csv. » ; la base a changé entre la simulation et l'import : le bilan dit quelles lignes ont changé de case.
- **Exigences :** EX-QDD-001 à 005, 010, 011, 032.

### UC-QDD2 — Un administrateur rattrape une suppression

- **Déclencheur :** un dossier de mandat a été supprimé par erreur.
- **Scénario nominal :** 1. L'administrateur ouvre la Corbeille. 2. Il voit qui a supprimé et quand, et la date d'effacement. 3. Il choisit « Restaurer » ; le dossier revient avec ses activités.
- **Variantes :** le téléphone du dossier appartient entre-temps à un autre dossier ouvert : la restauration se fait, puis la paire est proposée à la fusion (R-QDD-07).
- **Exigences :** EX-QDD-021 à 023.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-QDD-01 | Normalisation : espaces, points, tirets et parenthèses retirés ; `00` devient `+` ; un numéro marocain local (05, 06 ou 07 suivi de 8 chiffres) devient `+212` suivi des 9 derniers chiffres ; `+2120…` est corrigé en `+212…`. Un numéro illisible est gardé tel quel et signalé, jamais refusé pour ce seul motif. | `owner/PhoneNumbers.normalize` (existe), à appeler à chaque enregistrement de dossier et de partie prenante |
| R-QDD-02 | Rapprochement : téléphone normalisé d'abord, e-mail ensuite. Un nom proche ne rapproche jamais tout seul : il propose une paire dans la liste « Doublons possibles ». | Recherche de doublons commune à la saisie, aux imports, aux formulaires publics et à l'API |
| R-QDD-03 | Un doublon est un dossier ouvert (ni gagné ni perdu) de la même agence. Atlas ne compare jamais les dossiers de deux agences. | Idem |
| R-QDD-04 | La simulation n'écrit rien. L'import réel relit le fichier et refait tous les contrôles ; si le résultat diffère de la simulation, le bilan dit quelles lignes ont changé. | Services d'import |
| R-QDD-05 | Corbeille : 14 jours, décidé par Adel le 2026-12-25, la même durée pour toutes les agences. | Tâche d'effacement quotidienne |
| R-QDD-06 | L'effacement demandé au titre de la loi 09-08 ne passe pas par la corbeille et ne peut pas être annulé. | Effacement |
| R-QDD-07 | Restaurer un dossier dont le téléphone ou l'e-mail appartient entre-temps à un autre dossier ouvert : la restauration se fait, puis la paire est proposée à la fusion. | Corbeille |
| R-QDD-08 | Un import ne donne jamais de consentement, quel que soit le contenu du fichier (étend R-CTC-04 de SF-18 aux imports Excel et CSV). | Services d'import |
| R-QDD-09 | Une preuve de consentement ne se modifie pas : un nouvel accord, un refus ou un retrait s'ajoute à l'historique (`consentement_event`). Un accord noté par un membre est toujours signé de l'agent : la preuve du client ne vient que de sa page de confirmation, de son espace ou du portail. | `ConsentementService.createByMember`, `updateByMember` |
| R-QDD-10 | Droits : voir § 7. | `AccessPolicy` |
| R-QDD-11 | Une annonce publiée mise en corbeille sort du portail et des flux au plus tard au prochain passage de diffusion ; restaurée, elle revient en brouillon, jamais directement en ligne. | Publication, flux de diffusion |

## 6. Modèle de données

Fait au lot 1 (V249 pour H2 et PostgreSQL, V250 pour PostgreSQL) : téléphone normalisé dans la colonne existante de `contact` et `lead` (pas de colonne à part) ; e-mail comparé en minuscules ; `import_job.kind`, `sheet_name`, `created_count`, `completed_count` ; `contact.import_job_id`, `lead.import_job_id` ; `normalized_phone` (ancienne valeur des numéros réécrits) ; preuve dans `consentement.meta_json`. Proposition d'origine, pour les lots suivants :

- `dossier` et `partie_prenante` : téléphone normalisé indexé (colonne `phone_normalized` ou valeur normalisée dans la colonne existante, à trancher), e-mail comparé en minuscules ; migration Flyway qui normalise les numéros existants et liste ceux qui restent illisibles.
- `dossier` et `annonce` : `deleted_at`, `deleted_by` ; filtre Hibernate à côté de `orgIdFilter` pour ne jamais lire un élément en corbeille.
- `import_job` : feuille lue, compteurs séparés (créées, complétées, ignorées, refusées) ; lot 3 : lignes `import_job_record` (fiche, action) pour l'annulation.
- `consentement.meta` : `consentText`, `consentTextVersion` et `consentLanguage` pour toutes les sources (portail, vitrine, lien de confirmation, API, agent).
- `duplicate_dismissal` (lot 2) : paires marquées « Pas un doublon ».
- `personal_email_domain` (lot 3) : liste tenue par la plateforme.

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT | OWNER | Visiteur |
|---|---|---|---|---|---|
| Simuler et lancer un import d'annonces | Oui | Oui | Oui | Non | Non |
| Simuler et lancer un import de contacts, sociétés, leads ou dossiers (SF-03, EX-CRM-046) | Oui | Oui | Non | Non | Non |
| Choisir « Remplacer » à l'import | Oui | Non | Non | Non | Non |
| Voir les doublons à la création | Oui | Oui | Oui | Non | Non |
| Liste « Doublons possibles » et fusion | Oui | Oui | Non | Non | Non |
| Corbeille, restauration, effacement | Oui | Non | Non | Non | Non |
| Annulation d'un import (SF-03, Q1) | Oui | Oui | Non | Non | Non |

## 8. API

| Méthode | Route (proposée) | Rôle | Réponses |
|---|---|---|---|
| POST | `/api/v1/annonces/import/simulate`, `/api/v1/leads/import/simulate` | Membre de l'agence | 200 avec les quatre compteurs et les lignes ; 400 fichier illisible |
| GET | `/api/v1/dossiers/check-duplicates?phone=&email=` | Membre de l'agence | 200 liste, 204 aucun (étend la route actuelle, téléphone seul) |
| GET, POST | `/api/v1/dossiers/duplicates`, `/api/v1/dossiers/merge` | Manager, administrateur | 200 ; 409 si un des deux dossiers a changé depuis l'écran |
| GET, POST | `/api/v1/trash`, `/api/v1/trash/{type}/{id}/restore` | Administrateur | 200 ; 404 hors agence |

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| Fenêtres d'import (annonces, leads) | Simulation et bilan | Choisir la feuille, associer les colonnes, simuler, importer, télécharger le bilan |
| Création de dossier | Alerte doublon | Ouvrir le dossier existant ou continuer |
| `/pro/dossiers/doublons` (lot 2) | Doublons possibles | Fusionner, marquer « Pas un doublon » |
| *Paramètres → Agence → Corbeille* (lot 2) | Corbeille | Restaurer, effacer maintenant |
| Fiche dossier | Bloc « Preuve » | Lire texte, version, langue, date, source de chaque consentement |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Effacement définitif dans 2 jours d'un élément en corbeille | Administrateurs | Dans l'application | Non |
| Import terminé avec des lignes refusées | Auteur de l'import | Dans l'application | Non |

## 11. Conformité et sécurité

La preuve de consentement doit montrer, en cas de plainte à la CNDP, ce que la personne a accepté, quand, par quel canal et dans quelle langue. La corbeille garde des données personnelles 14 jours au plus ; une demande d'effacement 09-08 n'y passe pas. Le journal d'audit garde la trace d'une suppression et d'une fusion sans recopier nom, téléphone ni e-mail. Les textes de consentement en arabe sont à faire relire par un juriste et un locuteur natif avant le lancement.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-QDD-001 | EX-QDD-001 | Étant donné un fichier de 10 leads dont 3 déjà en base et 1 sans téléphone, quand l'agent lance la simulation, alors l'écran annonce 6 créés, 3 complétés, 1 refusé et aucune ligne n'est écrite en base. | `DataQualityLot1BackendE2ETest.ca001_*` |
| CA-QDD-002 | EX-QDD-002 | Étant donné un fichier Excel de leads avec les en-têtes « Nom », « Téléphone », « E-mail », alors la correspondance est proposée sans saisie. | `DataQualityLot1BackendE2ETest.ca002_ca004_*` |
| CA-QDD-003 | EX-QDD-003 | Étant donné un dossier avec un e-mail et une ligne du fichier de même téléphone sans e-mail, quand l'import se fait en « Compléter », alors l'e-mail existant est gardé. | `DataQualityLot1BackendE2ETest.ca001_ca003_ca032_*` |
| CA-QDD-004 | EX-QDD-004 | Étant donné un classeur de deux feuilles, alors Atlas demande laquelle importer avant la simulation. | `DataQualityLot1BackendE2ETest.ca002_ca004_*`, `listing-import-dialog.component.spec.ts` |
| CA-QDD-005 | EX-QDD-005, R-QDD-04 | Étant donné un dossier créé à la main entre la simulation et l'import, alors le bilan indique la ligne passée de « créé » à « complété ». | `DataQualityLot1BackendE2ETest.ca005_*` |
| CA-QDD-010 | EX-QDD-010, 011 | Étant donné un dossier ouvert avec `+212600000000`, quand un lead arrive avec `06 00 00 00 00` par le portail, l'API ou un import, alors il est reconnu comme doublon. | `DataQualityLot1BackendE2ETest.ca010_ca011_ca014_*` |
| CA-QDD-011 | EX-QDD-011 | Étant donné un dossier avec `Sara@Mail.ma`, quand un lead arrive avec `sara@mail.ma` et un autre téléphone, alors il est reconnu comme doublon. | `DataQualityLot1BackendE2ETest.ca010_ca011_ca014_*` |
| CA-QDD-012 | EX-QDD-013 | Étant donné un fichier de 3 annonces du même propriétaire, alors une seule fiche de propriétaire (contact) existe après l'import ; chaque annonce garde son dossier de mandat (ADR 0015). Étant donné un propriétaire déjà connu, alors la simulation le propose et l'import ne le rattache que si l'agent a coché sa ligne ; sinon une nouvelle fiche est créée. | `DataQualityLot1BackendE2ETest.ca012_*` |
| CA-QDD-013 | EX-QDD-014 | Étant donné des numéros `0612345678` et `abc` en base, après la migration, alors le premier vaut `+212612345678` et le second est listé comme illisible. | `DataQualityLot1BackendE2ETest.ex010_*` (liste) ; la migration V250 se vérifie sur PostgreSQL |
| CA-QDD-014 | R-QDD-03 | Étant donné le même numéro dans deux agences, alors aucune ne voit l'autre en doublon. | `DataQualityLot1BackendE2ETest.ca010_ca011_ca014_*` |
| CA-QDD-015 | EX-QDD-016, 034 | Étant donné deux dossiers fusionnés, alors la fiche gardée porte les activités, rendez-vous, messages et consentements des deux, et l'autre est en corbeille. | Sans test |
| CA-QDD-020 | EX-QDD-020 | Étant donné un filtre enregistré, quand l'agent le supprime, alors le message dit que les dossiers ne sont pas touchés et leur nombre est inchangé. | Sans test |
| CA-QDD-021 | EX-QDD-021, R-QDD-11 | Étant donné une annonce publiée mise en corbeille, alors elle n'apparaît plus sur le portail, dans le flux Mubawab, dans l'API ni dans la recherche ; restaurée, elle est en brouillon. | Sans test |
| CA-QDD-022 | EX-QDD-023, R-QDD-05 | Étant donné un dossier en corbeille depuis 14 jours, quand la tâche d'effacement passe, alors il n'existe plus en base ni dans l'index, et le journal d'audit garde l'événement sans nom ni téléphone. | Sans test |
| CA-QDD-023 | EX-QDD-024, R-QDD-06 | Étant donné une demande d'effacement 09-08, alors le dossier n'apparaît pas dans la corbeille. | Sans test |
| CA-QDD-030 | EX-QDD-030 | Étant donné un visiteur du portail en arabe, quand il envoie une demande, alors le consentement enregistré porte le texte arabe affiché et la langue `ar`. | `DataQualityLot1BackendE2ETest.ca030_*` |
| CA-QDD-031 | EX-QDD-031 | Étant donné un lien de confirmation accepté, alors le consentement porte le texte et la version de la page. | `DataQualityLot1BackendE2ETest.ca031_*` |
| CA-QDD-032 | EX-QDD-032, R-QDD-08 | Étant donné un fichier avec une colonne « Consentement : oui », après import, alors aucun consentement n'est « Donné » et la fiche affiche « Non renseigné » avec le nom du fichier. | `DataQualityLot1BackendE2ETest.ca001_ca003_ca032_*` |
| CA-QDD-040 | EX-QDD-041 | Étant donné l'envoi vers HubSpot activé, quand un dossier avec `@menara.ma` est envoyé, alors le contact HubSpot n'a aucune entreprise associée. | Sans test |

## 13. Indicateurs

- Part des lignes importées comptées « complétées » plutôt que « créées » (doublons évités).
- Nombre de dossiers restaurés depuis la corbeille par mois.
- Part des consentements dont la preuve porte texte, version et langue (cible : 100 % des nouveaux).

## 14. Décisions et questions ouvertes

| ID | Sujet | Proposition | Statut |
|---|---|---|---|
| D-QDD-01 | Lot 1 avant le lancement | Oui, même si une partie des intégrations glisse (Adel, 2026-12-25) | Décidé |
| D-QDD-02 | Une seule spec | SF-31 regroupe import, doublons, suppression et consentement (Adel, 2026-12-25) | Décidé |
| D-QDD-03 | Durée de la corbeille | 14 jours (Adel, 2026-12-25) | Décidé |
| D-QDD-04 | Calendrier | Lot 1 en janvier 2027, en premier ; lots 2 et 3a d'avril à mai 2027 ; lot 3b avec SF-21 (validé par Adel le 2026-12-25, CH-020) | Décidé |
| Q-QDD-01 | Faut-il un objet « contact » séparé du dossier ? SF-18 et SF-21 parlent de contacts sans dossier, qu'Atlas n'a pas. | Oui : contact, lead, opportunité, client et compte séparés (ADR 0015) | Décidé le 2026-12-26 |
| Q-QDD-02 | Si le lot 1 dépasse sa place en janvier, que reporte-t-on ? | Sans objet : le lot 1 est codé en entier (2026-12-28) | Clos |
| Q-QDD-03 | Qui peut choisir « Remplacer » à l'import ? | L'administrateur seul ; le responsable et l'agent n'ont que « Compléter » et « Ignorer » (Adel, 2026-12-28) | Décidé |
| Q-QDD-08 | L'import d'annonces rattache-t-il seul un propriétaire déjà connu ? EX-QDD-013 le demandait, EX-CRM-003 l'interdit. | Non : la simulation le propose, l'agent coche les lignes à rattacher, les autres reçoivent un nouveau propriétaire (Adel, 2026-12-28) | Décidé |
| Q-QDD-04 | Qu'est-ce qu'un « nom très proche » ? | Même nom sans accents ni majuscules, dans la même agence, sans IA au départ | À décider |
| Q-QDD-05 | Que met-on en corbeille ? | Dossiers et annonces seulement ; leurs documents, rendez-vous et parties prenantes les suivent | À décider |
| Q-QDD-06 | Textes de consentement en arabe | Relecture par un juriste et un locuteur natif avant le lancement, avec les autres textes acheteur | À faire |
| Q-QDD-07 | Liste des domaines personnels | Liste de départ dans le code, tenue ensuite par l'équipe Atlas dans la console plateforme | À décider |
