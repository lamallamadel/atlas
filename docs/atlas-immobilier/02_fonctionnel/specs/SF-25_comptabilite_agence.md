# SF-25 Comptabilité de l'agence : facturer ses honoraires depuis le dossier et les retrouver dans son logiciel comptable

> **Type** : TO-BE  
> **Statut** : Brouillon. Livré : rôle `ACCOUNTANT` (lot 2.0) ; domaine et API des demandes, avoirs et règlements (lot 2.1) ; connexion à Odoo et correspondances par l'API (lot 2.2). Pas encore d'écran ni d'envoi de documents. Module construit de fin juillet à fin octobre 2027, après le lancement, avec un pilote fin octobre (D-CPT-13 du 2026-12-24 ; « Intégrations d'abord », décision d'Adel du 2026-12-15, le plaçait d'avril à juin). Décisions D-CPT-01 à 10 prises par Adel le 2026-12-15 ; D-CPT-11 attend un comptable.  
> **Source de vérité** : Oui (demandes de facture d'honoraires, avoirs, règlements des clients, synchronisation avec le logiciel comptable de l'agence)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-15, sur `master` au commit `cfae93f`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-15_socle_integrations.md` (connexion d'agence, écran Paramètres → Intégrations, option `addon.integrations`)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md` et `SF-07_mandat_signature.md` (honoraires du mandat, payeur de la commission)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (factures d'Atlas aux agences, flux distinct)  
- `docs/adr/0001-outbox-pattern-for-messaging.md`, `docs/adr/0003-multi-tenant-isolation-strategy.md`, `docs/adr/0007-flyway-en-production.md`  
- Document d'architecture du module (pilotage, hors dépôt) : schéma, ports, idempotence, gestion des erreurs

## 1. En bref

Quand une vente ou une location aboutit, l'agence doit facturer ses honoraires à son client, encaisser, puis tout retrouver dans sa comptabilité. Aujourd'hui, rien dans Atlas ne le permet : le dossier passe à `WON` sans montant final, et la seule facturation du code est celle d'Atlas à ses agences (`billing/`, numéros `ATL-…`). Cette spec ajoute la **demande de facture d'honoraires** préparée depuis le dossier et le mandat, les **avoirs**, la **saisie des règlements** des clients, et leur envoi vers le **logiciel comptable que chaque agence relie elle-même** : Odoo d'abord, Hisab ensuite.

Le logiciel comptable reste maître : il émet la facture légale (numéro, PDF) et génère les écritures du plan comptable marocain (CGNC). Atlas prépare, envoie, suit l'état et ne crée jamais une facture en double, même quand le logiciel est en panne.

Calendrier (revu le 2026-12-24) : phase 0 et domaine de fin juillet à fin août 2027, envoi vers Odoo en septembre, fiabilité et pilote en octobre ; Hisab, copie du PDF et facturation électronique DGI ensuite.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Administrateur d'agence | `ADMIN` | Relie le logiciel comptable, règle les correspondances (taxes, journaux, articles), valide les demandes, saisit les règlements, traite la revue |
| Comptable de l'agence | `ACCOUNTANT` (rôle livré au lot 2.0) | Valide les demandes, émet les avoirs, saisit les règlements, traite la revue ; ne relie pas le logiciel |
| Manager | `MANAGER` | Prépare les demandes, voit leur état |
| Agent | `PRO` | Prépare la demande de ses dossiers, voit l'état comptable du dossier |
| Équipe Atlas | `SUPER_ADMIN` | Voit le journal technique sans contenu, suspend un connecteur pour toutes les agences en cas d'incident |
| Logiciel comptable de l'agence (Odoo, Hisab) | aucun | Émet la facture, l'avoir et le règlement ; génère les écritures |

## 3. Périmètre

**Inclus :** fiche client facturé avec identifiants fiscaux (ICE, IF, RC) ; demande de facture d'honoraires depuis un dossier gagné et son mandat ; lignes, taux de TVA marocains et totaux ; validation ; envoi au logiciel et retour du numéro légal ; avoirs totaux ou partiels ; saisie des règlements (virement, carte sur le terminal de l'agence, chèque, espèces) et lettrage dans le logiciel ; connexion et correspondances par agence ; file d'envoi avec essais et revue manuelle ; contrôle régulier entre Atlas et le logiciel ; journal des échanges.

**Exclu :** factures d'Atlas aux agences (SF-08, `billing/`) ; écritures comptables envoyées par Atlas (le logiciel les génère) ; déclaration de TVA ; paiement en ligne des clients (aucun prestataire ouvert à une société marocaine dans le code) ; factures fournisseurs de l'agence ; OMAG (non prévu).

## 4. Exigences et parcours

| ID | Exigence | État |
|---|---|---|
| EX-CPT-001 | L'administrateur doit pouvoir relier le logiciel comptable de l'agence (connexion d'agence SF-15, produit `ACCOUNTING`) avec son adresse, sa base et une clé d'API d'un utilisateur technique ; Atlas vérifie la connexion avant de l'enregistrer. | Partiel (lot 2.2 : API et vérification ; carte de l'écran au lot 2.4) |
| EX-CPT-002 | Atlas doit lire dans le logiciel ses taxes, journaux, articles et dates de clôture, et l'administrateur doit associer chaque taux de TVA, chaque mode de règlement et chaque type d'honoraire à l'un d'eux. | Partiel (lot 2.2 : lecture et correspondances par l'API ; écran au lot 2.4) |
| EX-CPT-003 | Une demande ne doit pas pouvoir être validée tant qu'un taux, un journal ou un article qu'elle utilise n'a pas de correspondance. | Fait (lot 2.2, `FeeRequestBackendE2ETest`) |
| EX-CPT-004 | Depuis un dossier gagné, l'agent doit pouvoir préparer une demande de facture : Atlas propose les lignes à partir du mandat (honoraire en pourcentage ou forfait, payeur) et du prix final saisi. | Partiel (lot 2.1 : domaine et API, écran au lot 2.4) |
| EX-CPT-005 | Quand le payeur de la commission est partagé, Atlas doit préparer une demande par payeur, selon la répartition saisie. | Partiel (lot 2.1 : domaine et API, écran au lot 2.4) |
| EX-CPT-006 | La fiche client facturé doit porter le nom légal, l'adresse et, pour une entreprise, l'ICE (15 chiffres, obligatoire), l'IF et le RC avec son tribunal. | Partiel (lot 2.1 : domaine et API, écran au lot 2.4) |
| EX-CPT-007 | Chaque ligne doit porter un taux de TVA parmi 0, 7, 10, 14 et 20 % ; Atlas calcule HT, TVA et TTC ligne par ligne, arrondis au centime. | Partiel (lot 2.1 : domaine et API, écran au lot 2.4) |
| EX-CPT-008 | Seuls l'administrateur et le comptable doivent pouvoir valider une demande ; la validation l'envoie au logiciel. | Partiel (lot 2.1 : droits et contrôles ; l'envoi au logiciel vient au lot 2.3) |
| EX-CPT-009 | Atlas ne doit jamais numéroter une facture : la demande affiche « Demande n° … » et le document porte « Demande de facture, ne vaut pas facture » jusqu'au retour du numéro légal du logiciel. | Partiel (lot 2.1 : aucune numérotation, « Demande n° … » ; émission au lot 2.3) |
| EX-CPT-010 | Une facture émise ne doit plus être modifiée ni supprimée ; toute correction passe par un avoir total ou partiel lié à la facture d'origine. | Partiel (lot 2.1 : domaine et API, écran au lot 2.4) |
| EX-CPT-011 | L'administrateur et le comptable doivent pouvoir saisir un règlement (mode, montant, date, référence du chèque ou du virement, banque) et l'annuler avec un motif ; le règlement est envoyé au logiciel et lettré avec la facture. | Partiel (lot 2.1 : domaine et API, écran au lot 2.4) |
| EX-CPT-012 | Un règlement supérieur au reste dû doit partir en revue au lieu d'être envoyé. | Partiel (lot 2.1 : le trop-perçu reste en revue, non compté ; la file de revue vient au lot 2.4) |
| EX-CPT-013 | Chaque envoi doit passer par une file propre à la comptabilité, avec essais espacés, et ne jamais créer deux fois le même client, la même facture ou le même règlement dans le logiciel. | Fait (lot 2.3, `AccountingOutboxBackendE2ETest`) |
| EX-CPT-014 | Quand le logiciel est injoignable, la demande doit attendre (« En attente d'émission ») sans document provisoire remis au client. | Partiel (lot 2.3 : aucun numéro tant que le logiciel ne répond pas ; libellé « En attente d'émission » à l'écran au lot 2.4) |
| EX-CPT-015 | Un rejet du logiciel (ICE invalide, période clôturée, taxe absente, totaux différents, client en double, droits insuffisants) doit placer l'opération en revue manuelle, avec le motif en français. | Partiel (lot 2.3 : revue manuelle avec motif en français ; écran au lot 2.4) |
| EX-CPT-016 | L'écran de revue doit permettre de relancer, de lier à un document existant du logiciel, de marquer comme traité dans le logiciel ou d'annuler une opération jamais émise ; chaque action est tracée. | Fait (lot 2.4) |
| EX-CPT-017 | Le dossier doit montrer l'état comptable de ses demandes : brouillon, en attente, émise sous le n° X, payée, à traiter. | Fait (lot 2.4) |
| EX-CPT-018 | Atlas doit relire régulièrement l'état des factures dans le logiciel (validée, payée, reste dû) et signaler chaque écart sans le corriger seul. | Fait (lot 2.4) |
| EX-CPT-019 | Chaque échange avec le logiciel doit être journalisé, sans clé d'API ni trace technique ; le contenu des échanges est purgé après 24 mois, l'audit des actions est gardé. | Fait (lot 2.3 : `accounting_sync_log`, contenu effacé après 24 mois) |
| EX-CPT-020 | Atlas doit prévenir l'administrateur avant l'expiration de la clé d'API, puis suspendre les envois à l'échéance sans perdre les opérations en attente. | Fait (lot 2.4) |
| EX-CPT-021 | Le module doit être ouvert par l'option `addon.integrations`, sans option à part. | Fait |
| EX-CPT-022 | Un second connecteur, Hisab, doit pouvoir être ajouté sans changer les demandes, les règlements ni l'écran de revue. | À faire |

### UC-CPT1 — Facturer les honoraires d'une vente conclue

- **Déclencheur :** le dossier passe à `WON` ; Atlas propose « Préparer la facture d'honoraires ».
- **Scénario nominal :** 1. L'agent saisit le prix final et vérifie le payeur. 2. Atlas propose le client facturé et les lignes, TVA comprise. 3. Le comptable relit et valide. 4. Atlas envoie le client puis la facture au logiciel, qui la valide et rend son numéro. 5. Le dossier affiche « Émise sous le n° … ».
- **Variantes et erreurs :** client entreprise sans ICE : validation refusée. Payeur partagé : deux demandes. Logiciel en panne : « En attente d'émission », envoi à son retour. Période clôturée ou totaux différents : revue manuelle, la facture reste en brouillon dans le logiciel.
- **Exigences :** EX-CPT-003 à 009, 013 à 015, 017.

### UC-CPT2 — Encaisser un chèque

- **Déclencheur :** le client remet un chèque.
- **Scénario nominal :** 1. Le comptable saisit le règlement (montant, date, numéro, banque). 2. Atlas l'envoie au logiciel dans le journal des chèques et le lettre avec la facture. 3. La facture passe à « Payée » quand le reste dû est nul.
- **Variantes et erreurs :** montant supérieur au reste dû : revue. Chèque rejeté : le comptable annule le règlement avec un motif ; Atlas annule le paiement dans le logiciel.
- **Exigences :** EX-CPT-011, 012, 018.

### UC-CPT3 — Corriger une facture émise

- **Déclencheur :** une erreur de montant ou de client sur une facture émise.
- **Scénario nominal :** 1. Le comptable émet un avoir total ou partiel avec un motif. 2. Atlas l'envoie, lié à la facture d'origine. 3. Si besoin, une nouvelle demande est préparée.
- **Exigences :** EX-CPT-010, 013.

### UC-CPT4 — Relier Odoo

- **Déclencheur :** l'administrateur choisit « Relier » sur la carte Comptabilité de l'onglet Agence.
- **Scénario nominal :** 1. Il saisit l'adresse, la base et la clé d'API d'un utilisateur technique créé dans Odoo. 2. Atlas vérifie la version, la société et les droits. 3. Atlas lit taxes, journaux et articles ; l'administrateur fait les correspondances. 4. La carte passe à « Connectée ».
- **Variantes et erreurs :** Odoo Online sans formule Custom : l'API est fermée, Atlas l'explique. Société d'Odoo dont l'ICE diffère de celui de l'agence : avertissement.
- **Exigences :** EX-CPT-001, 002, 020.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-CPT-01 | Le logiciel comptable émet la facture légale et génère les écritures ; Atlas n'envoie jamais d'écriture comptable. | Connecteur |
| R-CPT-02 | Atlas ne numérote jamais une facture d'agence ; la numérotation continue reste au logiciel (article 145 du CGI). | Demande de facture |
| R-CPT-03 | Une facture émise est figée ; une correction passe par un avoir, jamais par une modification ou une suppression, ni dans Atlas ni dans le logiciel. | Base (verrou) et connecteur |
| R-CPT-04 | Chaque document envoyé porte une référence Atlas unique, cherchée dans le logiciel avant toute création ; une réponse perdue fait chercher avant de recréer. | File comptable |
| R-CPT-05 | Une seule opération à la fois par connexion ; le client part avant la facture, la facture avant l'avoir et le règlement. | File comptable |
| R-CPT-06 | Essais à 30 s, 2 min, 10 min, 30 min, 2 h, 6 h, 12 h et 24 h ; après le huitième, l'opération passe en échec, visible en revue. | File comptable |
| R-CPT-07 | Un rejet métier ne se relance pas seul : il passe en revue manuelle. Une période clôturée passe toujours en revue (pas de report automatique de date). | File comptable |
| R-CPT-08 | Les règlements sont saisis dans Atlas et envoyés au logiciel ; ceux lus dans le logiciel servent seulement au contrôle. | Règlements |
| R-CPT-09 | Une facture n'est validée dans le logiciel que si ses totaux HT, TVA et TTC sont égaux au centime à ceux d'Atlas. | Connecteur |
| R-CPT-10 | Un écart trouvé au contrôle n'est jamais corrigé automatiquement : il est signalé, l'agence décide. | Contrôle |
| R-CPT-11 | Un changement de banque, de compte ou de destinataire de paiement reçu du logiciel n'est jamais appliqué : il est signalé. | Contrôle |

## 6. Modèle de données

Proposition, à confirmer au développement (migration à numéroter au moment du travail, ADR 0007 : lancée à la main en production). Toutes les tables portent `org_id` et le filtre `orgIdFilter`.

- `accounting_connection` : complète `integration_connection` (produit `ACCOUNTING`, portée `ORG`) avec le fournisseur (`ODOO`, `HISAB`), le transport, l'adresse, la base, la clé d'API chiffrée (Jasypt) et sa date d'expiration, la société du logiciel, l'état, le curseur de lecture et les dates de clôture lues. Une connexion active par agence.
- `accounting_tax_mapping`, `accounting_journal_mapping`, `accounting_fee_mapping` : correspondances vers les identifiants du logiciel, avec un code CGNC indicatif (4455, 5141, 5161, 7124 ou 7127) à confirmer par le comptable.
- `billing_party` : client facturé, avec ICE, IF, RC et tribunal ; ICE obligatoire pour une entreprise.
- `fee_invoice_request` et `fee_invoice_line` : demande de facture ou d'avoir, lignes, totaux, numéro légal rendu, état (`DRAFT`, `READY`, `ISSUING`, `ISSUED`, `PARTIALLY_PAID`, `PAID`, `CREDITED`, `REVIEW`, `CANCELLED`) ; verrou en base sur une facture émise.
- `fee_payment` : règlement d'un client.

Lot 2.1 (fait, migrations V211 et, en PostgreSQL seulement, V212 pour le verrou) : `billing_party`, `fee_invoice_request`, `fee_invoice_line` et `fee_payment` existent, avec le filtre d'agence et, pour les trois dernières, le filtre « mes dossiers ». Les montants sont en centimes. La référence Atlas (`AT-<agence>-<id>`) se déduit de la demande, sans colonne. Un avoir est une `fee_invoice_request` de type `CREDIT_NOTE` liée à la facture d'origine (`credited_request_id`), ses lignes à celles de la facture (`credited_line_id`). Le verrou d'une facture émise est fait dans l'entité (H2 et PostgreSQL) et par deux triggers PostgreSQL. Lot 2.2 (fait, migration V213) : `accounting_connection` (une par agence) garde l'adresse, la base, l'identifiant JSON-RPC, le transport, la version, la société, les dates de clôture et le paramétrage lu (`setup_json`) ; la clé d'API n'y est pas : c'est le jeton chiffré de la connexion d'agence du socle (`integration_connection`, produit `ACCOUNTING`), effacé à la déconnexion. `accounting_tax_mapping` (taux, date de début, taxe), `accounting_journal_mapping` (journal des ventes et un journal par mode de règlement) et `accounting_fee_mapping` (article par type d'honoraire), avec leur compte CGNC indicatif. Lot 2.3 (fait, migration V214) : `accounting_outbox`, `accounting_external_ref`, `accounting_sync_log`.
- `accounting_external_ref` : correspondance entre un objet Atlas, sa référence Atlas et son identifiant dans le logiciel.
- `accounting_outbox` : file comptable (clé d'idempotence unique, dépendance, essais, état `PENDING`, `IN_PROGRESS`, `SYNCED`, `FAILED`, `MANUAL_REVIEW`, `CANCELLED`).
- `accounting_sync_log` : journal des échanges en ajout seul, sans secret.
- `accounting_recon_finding` : écarts trouvés au contrôle.

## 7. Rôles et droits

| Action | ADMIN | ACCOUNTANT | MANAGER | AGENT (`PRO`) | OWNER |
|---|---|---|---|---|---|
| Relier ou délier le logiciel, régler les correspondances | Oui | Non | Non | Non | Non |
| Préparer une demande de facture | Oui | Oui | Oui | Ses dossiers | Non |
| Valider une demande, émettre un avoir | Oui | Oui | Non | Non | Non |
| Saisir ou annuler un règlement | Oui | Oui | Non | Non | Non |
| Traiter la revue | Oui | Oui | Non | Non | Non |
| Voir l'état comptable du dossier | Oui | Oui | Oui | Ses dossiers | Non |

## 8. API

Proposition : `POST`/`DELETE /api/v1/integrations/accounting/connection`, `POST /api/v1/integrations/accounting/connection/refresh-setup`, `GET`/`PUT /api/v1/integrations/accounting/mappings` (`ADMIN`) ; `POST /api/v1/dossiers/{id}/fee-requests`, `GET`/`PUT /api/v1/fee-requests/{id}`, `POST /api/v1/fee-requests/{id}/validate`, `POST /api/v1/fee-requests/{id}/credit-notes` ; `POST /api/v1/fee-requests/{id}/payments`, `POST /api/v1/fee-payments/{id}/cancel` ; `GET /api/v1/accounting/review`, `POST /api/v1/accounting/review/{id}/retry|link|handled|cancel` (`ADMIN`, `ACCOUNTANT`).

Lot 2.1 (fait, `accounting/FeeRequestController`, option `addon.integrations`) :
- `GET`/`POST /api/v1/dossiers/{id}/fee-requests` : lister et préparer (membres de l'agence, comptable). Le dossier doit être gagné (409 `DOSSIER_NOT_WON`) ; un honoraire en pourcentage demande le prix final (400 `SALE_PRICE_REQUIRED`) ; une demande par payeur (409 `FEE_REQUEST_EXISTS`).
- `GET`/`PUT /api/v1/fee-requests/{id}` : lire, compléter une demande en préparation (client facturé, lignes) ; une facture émise répond 409 `FEE_INVOICE_ISSUED`.
- `POST /api/v1/fee-requests/{id}/validate` (`ADMIN`, `ACCOUNTANT`) : client facturable, au moins une ligne ; 409 `ACCOUNTING_NOT_CONNECTED` tant que le logiciel n'est pas relié.
- `POST /api/v1/fee-requests/{id}/cancel` : abandon avec motif avant émission (une demande validée : `ADMIN`, `ACCOUNTANT`).
- `POST /api/v1/fee-requests/{id}/credit-notes` (`ADMIN`, `ACCOUNTANT`) : avoir total ou partiel avec motif, jamais plus que ce qui reste à créditer (avoirs en cours compris).
- `POST /api/v1/fee-requests/{id}/payments`, `POST /api/v1/fee-payments/{id}/cancel` (`ADMIN`, `ACCOUNTANT`) : règlement d'une facture émise (chèque : numéro et banque) ; au-delà du reste dû, il est gardé en `REVIEW`, ni compté ni envoyé.
- `GET`/`POST /api/v1/accounting/billing-parties`, `PUT …/{id}` : clients facturés de l'agence (ICE de 15 chiffres pour une entreprise).

Lot 2.2 (fait, `accounting/AccountingConnectionController`, option `addon.integrations`) :
- `GET /api/v1/integrations/accounting/connection` (`ADMIN`, `MANAGER`) : état, sans clé ; `DECONNECTEE` si rien n'est relié.
- `POST …/connection` (`ADMIN`) : adresse en https (jamais le réseau interne), base, clé d'API, date d'expiration de la clé, identifiant de l'utilisateur technique pour Odoo 17 et 18. Atlas lit la version (`GET /web/version`, sinon JSON-RPC), choisit JSON-2 (Odoo 19 et plus) ou JSON-RPC (17 et 18), lit la société, vérifie l'accès aux factures, taxes, journaux et articles, puis lit le paramétrage. Un refus répond 400 avec son motif (`ACCOUNTING_KEY_REFUSED`, `ACCOUNTING_RIGHTS_MISSING`, `ACCOUNTING_API_CLOSED` sur Odoo Online sans formule Custom, `ACCOUNTING_VERSION_UNSUPPORTED`, `ACCOUNTING_DATABASE_UNKNOWN`, `ACCOUNTING_URL_REFUSED`…), une panne 503 `ACCOUNTING_UNAVAILABLE` ; rien n'est enregistré. Un autre logiciel relié répond 409 `ACCOUNTING_ALREADY_CONNECTED`. Avertissements sans blocage : ICE de la société d'Odoo différent de celui de l'agence, date d'expiration absente ou au-delà de trois mois.
- **Changer de logiciel** : délier puis relier un autre. L'ancien garde ses factures émises, en lecture seule (règlement et avoir refusés, 409 `ACCOUNTING_SOFTWARE_REPLACED`) ; les envois non partis passent en revue, relancés à la main vers le nouveau. Revenir à l'ancien le réactive ; une nouvelle adresse où la dernière facture se retrouve garde la même connexion.
- `DELETE …/connection` (`ADMIN`) : clé effacée, correspondances gardées ; reliées à une autre base, elles repartent de zéro.
- `POST …/connection/refresh-setup` (`ADMIN`) : relit le paramétrage ; une clé refusée passe la connexion à « à reconnecter ».
- `GET`/`PUT /api/v1/integrations/accounting/mappings` : correspondances proposées et faites ; chaque identifiant doit venir du paramétrage lu, une taxe au même taux et hors TTC, un journal du bon type. La validation d'une demande les exige pour ses taux et ses types d'honoraires, plus le journal des ventes (409 `ACCOUNTING_MAPPING_MISSING`).

Pas encore fait : la vérification des droits de création (contrôlés au premier envoi, lot 2.3).

Lot 2.3 (fait, `accounting/AccountingOutboxService`, `AccountingOutboxWorker`, migration V214) : file `accounting_outbox` (clé d'idempotence unique par connexion, dépendance client → facture → avoir et règlement), `accounting_external_ref` (objet Atlas ↔ identifiant du logiciel) et `accounting_sync_log` (ajout seul, message en français, effacé après 24 mois). Valider une demande, créer un avoir (qui exige désormais le logiciel relié et ses correspondances, et part validé) ou saisir un règlement compté met en file ; l'envoi part juste après le commit, puis une tâche toutes les 30 s reprend ce qui reste. Une opération par transaction sous le verrou de ligne de `accounting_connection`. Avant de créer, Atlas cherche la référence Atlas dans Odoo (client `AT-<org>-P<id>` dans `ref`, facture et avoir `AT-<org>-<id>` dans `ref`, règlement `AT-<org>-R<id>` dans le mémo) ; une facture n'est validée dans Odoo que si ses totaux sont ceux d'Atlas au centime ; une période clôturée (dates lues dans Odoo) ou un refus d'Odoo passe en revue (`MANUAL_REVIEW`, demande `REVIEW`) ; une panne est réessayée (30 s … 24 h, ou le délai demandé par Odoo), puis `FAILED` au huitième essai ; une clé refusée met la connexion « à reconnecter » sans compter d'essai. Le règlement passe par l'assistant de règlement d'Odoo, qui le lettre avec la facture ; un règlement annulé part annulé s'il était déjà dans Odoo, sinon il ne part plus.

Limites connues du lot 2.3 : pendant une panne à l'étape du client, la demande reste « validée » (`READY`) ; l'envoi juste après le commit se fait dans la requête (elle attend la réponse d'Odoo, 20 s au plus par appel) ; l'alerte à l'administrateur après 2 h sans réponse, l'écran de revue et le libellé « En attente d'émission » viennent au lot 2.4 ; le client facturé n'est pas mis à jour dans Odoo s'il change après son premier envoi ; l'ICE part dans le n° fiscal (`vat`) du client Odoo, à confirmer au pilote selon la localisation marocaine installée.

Lot 2.4 (fait, `AccountingReviewService`, `AccountingReconciliationService`, migration V215) :
- **Revue** (`GET /api/v1/accounting/review`, ADMIN et ACCOUNTANT) : opérations refusées (`MANUAL_REVIEW`) ou en échec (`FAILED`), écarts du contrôle ouverts et règlements au-delà du reste dû. Actions `POST …/review/{id}/retry` (nouvel essai tout de suite, compteur à zéro, demande `REVIEW` → `READY`), `/link` (document du logiciel déjà validé, totaux égaux au centime ; Atlas reprend son numéro), `/handled` (numéro légal obligatoire pour une facture ou un avoir), `/cancel` (motif ; seulement ce qui n'a jamais été émis), et `POST /api/v1/accounting/findings/{id}/resolve`. Chaque action est écrite au journal des échanges avec son auteur.
- **Contrôle quotidien** (4 h 15) : relit chaque facture émise non soldée et ouvre un écart `accounting_recon_finding` (introuvable, plus validée, montant changé, reste dû différent) sans rien corriger (R-CPT-10) ; un écart qui n'est plus observé se referme seul. R-CPT-11 n'a rien à surveiller tant qu'Atlas ne lit ni banque ni compte du logiciel.
- **Clé d'API** : avertissement à l'administrateur et au comptable 15 puis 3 jours avant l'échéance (une fois chacun, `key_warned_days`) ; une clé échue suspend la file et le contrôle sans perdre d'opération (EX-CPT-020).
- **Alertes** (`AgencyAlert` aux administrateurs et comptables, notification et e-mail) : envoi refusé, envoi en échec, logiciel sans réponse depuis plus de 2 h (6ᵉ essai), premier constat d'un écart.
- **Écrans** : page *Comptabilité* (`/pro/comptabilite?onglet=valider|encaisser|traiter`, ADMIN et ACCOUNTANT, accueil du comptable) qui lit `GET /api/v1/fee-requests?status=…` ; onglet *Facturation* de la fiche dossier (dossier gagné, module actif) ; carte *Logiciel comptable* de l'onglet *Agence* des intégrations (relier, correspondances, échéance de la clé, relire, délier ; le manager lit).

Limites connues du lot 2.4 : pas d'e-mail de relance si un élément de la revue reste non traité 24 h ; pas de notification « facture émise » à l'auteur de la demande ; le comptable n'ouvre pas la fiche dossier (il travaille depuis la page *Comptabilité*) ; le contrôle quotidien relit au plus les factures émises `ISSUED` et `PARTIALLY_PAID`, une par appel.

Point ouvert : la valeur d'honoraire du mandat est lue hors taxes (TVA ajoutée par-dessus) ; à confirmer avec un comptable, comme D-CPT-11.

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/integrations` onglet Agence | Carte Comptabilité | Relier, régler les correspondances, voir l'état et l'expiration de la clé |
| Fiche dossier, onglet Facturation (`?onglet=facturation`) | Demandes et règlements du dossier | Préparer, valider, encaisser, émettre un avoir, voir l'état |
| `/pro/comptabilite` (onglets À valider, À encaisser, À traiter) | Comptabilité | Valider, encaisser ; relancer, lier, marquer traité, annuler ; traiter les écarts |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Opération en revue ou en échec | `ADMIN` et `ACCOUNTANT` | In-app, puis e-mail si rien n'est traité en 24 h | Non |
| Clé d'API expirant dans 15 et 3 jours | `ADMIN` | In-app et e-mail | Non |
| Logiciel injoignable depuis 2 h | `ADMIN` | In-app | Non |
| Facture émise | L'auteur de la demande | In-app | Non |

## 11. Conformité et sécurité

- **Mentions et numérotation :** le logiciel porte les mentions de l'article 145 du CGI et la numérotation continue ; Atlas lui envoie tout ce dont il a besoin.
- **TVA :** taux 0, 7, 10, 14 et 20 % acceptés ; la réforme de la loi de finances 2024 ramène progressivement les taux à 0, 10 et 20 %, d'où des correspondances datées. Le taux des honoraires (20 % proposé) est à confirmer par un comptable (D-CPT-11).
- **Loi 09-08 :** l'agence est responsable du traitement ; Atlas agit pour son compte et n'envoie que le nécessaire (pas de téléphone ni de pièce d'identité). Finalité à ajouter à la déclaration CNDP ; un logiciel hébergé hors du Maroc est un transfert à signaler à la connexion (juriste, J2).
- **Conservation :** les pièces comptables restent dans le logiciel (10 ans, à confirmer) ; Atlas purge le contenu des échanges après 24 mois.
- **Sécurité :** clé chiffrée, jamais renvoyée ni journalisée ; utilisateur technique avec les seuls droits de facturation ; adresse en https seulement, contrôlée contre les adresses internes ; isolation par agence vérifiée à chaque envoi (R-INT-09).

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-CPT-001 | EX-CPT-013, R-CPT-04 | Étant donné un logiciel de test qui coupe la réponse après avoir créé la facture, quand l'envoi est relancé, alors le logiciel ne contient qu'une facture avec cette référence Atlas. | `AccountingOutboxBackendE2ETest` |
| CA-CPT-002 | R-CPT-05 | Étant donné deux workers lancés en même temps sur la même file, alors chaque opération n'est envoyée qu'une fois et dans l'ordre client, facture, règlement. | `AccountingOutboxBackendE2ETest` (deux envois simultanés, un seul document ; vérifié sans le verrou : le test échoue) |
| CA-CPT-003 | EX-CPT-009, R-CPT-02 | Étant donné une demande validée et un logiciel injoignable, alors aucune facture n'a de numéro dans Atlas et le dossier affiche « En attente d'émission ». | Partiel : `AccountingOutboxBackendE2ETest` (aucun numéro, demande non émise) ; libellé à l'écran au lot 2.4 |
| CA-CPT-004 | EX-CPT-010, R-CPT-03 | Étant donné une facture émise, quand on tente d'en modifier le montant ou de la supprimer, alors la base refuse ; un avoir lié est proposé. | `FeeRequestBackendE2ETest` (refus dans l'entité) ; trigger PostgreSQL V212, vérifié par la CI PostgreSQL |
| CA-CPT-005 | EX-CPT-006 | Étant donné un client entreprise dont l'ICE n'a pas 15 chiffres, alors la demande ne peut pas être validée. | `FeeRequestBackendE2ETest` |
| CA-CPT-006 | EX-CPT-015, R-CPT-07 | Étant donné une date de facture dans une période clôturée du logiciel, alors l'opération passe en revue manuelle avec le motif « Période clôturée » et n'est pas relancée seule. | `AccountingOutboxBackendE2ETest` |
| CA-CPT-007 | R-CPT-09 | Étant donné des totaux rendus par le logiciel différents d'un centime, alors la facture reste en brouillon dans le logiciel et l'opération passe en revue. | `AccountingOutboxBackendE2ETest` |
| CA-CPT-008 | EX-CPT-011, 012 | Étant donné un reste dû de 1 000 MAD, quand un chèque de 1 200 MAD est saisi, alors il part en revue et n'est pas envoyé. | `FeeRequestBackendE2ETest` |
| CA-CPT-009 | EX-CPT-008 | Étant donné un agent `PRO`, quand il tente de valider une demande, alors il reçoit un refus ; un `ACCOUNTANT` de la même agence peut la valider. | `FeeRequestBackendE2ETest` (agent et manager refusés ; le comptable passe les contrôles, refusé tant que le logiciel n'est pas relié) |
| CA-CPT-010 | R-INT-09 | Étant donné une demande d'une agence A, alors elle n'est jamais envoyée par la connexion d'une agence B. | Sans test |
| CA-CPT-011 | EX-CPT-019 | Étant donné un échange journalisé, alors il ne contient ni la clé d'API ni la trace technique du logiciel. | `AccountingOutboxBackendE2ETest` |

## 13. Indicateurs

Agences reliées par logiciel ; factures émises par mois ; délai entre validation et numéro légal ; opérations en revue et délai de traitement ; écarts trouvés au contrôle.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-CPT-01 | Quelles opérations ? | Les factures de chaque agence à ses clients (honoraires, commissions) ; chaque agence relie son propre logiciel | 2026-12-15 | Adel |
| D-CPT-02 | Premier logiciel | Odoo, par son API JSON-2 (Odoo 19 et plus) ; JSON-RPC pour Odoo 17 et 18 installés chez l'agence | 2026-12-15 | Adel |
| D-CPT-03 | Qui émet la facture et génère les écritures ? | Le logiciel comptable | 2026-12-15 | Adel |
| D-CPT-04 | Calendrier | Après le lancement : avril à juin 2027, pilote fin juin (« Intégrations d'abord », qui remplace « Avant mars » du même jour) | 2026-12-15 | Adel |
| D-CPT-05 | Offre | Inclus dans `addon.integrations` | 2026-12-15 | Adel |
| D-CPT-06 | Qui valide une demande ? | L'administrateur et un nouveau rôle comptable | 2026-12-15 | Adel |
| D-CPT-07 | Où se saisissent les règlements ? | Dans Atlas | 2026-12-15 | Adel |
| D-CPT-08 | Période clôturée | Revue manuelle | 2026-12-15 | Adel |
| D-CPT-09 | Logiciel en panne | La facture attend, sans document provisoire | 2026-12-15 | Adel |
| D-CPT-10 | Conservation des échanges ; second logiciel | 24 mois ; Hisab, après le pilote Odoo (son API reste à lire) | 2026-12-15 | Adel |
| D-CPT-11 | TVA des honoraires et comptes CGNC par défaut (3421, 4455, 7124 ou 7127, 5141, 5161) | Proposition : 20 % et ces comptes, en correspondances modifiables | — | À confirmer par un comptable |
| D-CPT-12 | Nom technique du rôle comptable | `ACCOUNTANT` : jamais `ROLE_PRO`, confiné à son compte et à la comptabilité (`AccountantScope`) | 2026-12-18 | Adel |
| D-CPT-13 | Calendrier revu | Fin juillet à fin octobre 2027, pilote fin octobre (remplace D-CPT-04) : décalé par les travaux sur l'IA avant le lancement (SF-27) et par le Passeport du bien, construit de mi-juin à mi-juillet 2027 (SF-30, D-PAS-10) | 2026-12-24 | Adel |
