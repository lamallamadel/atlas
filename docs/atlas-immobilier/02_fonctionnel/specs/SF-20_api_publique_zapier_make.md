# SF-20 API publique ouverte, Zapier et Make : l'agence branche Atlas sur ses autres outils sans développeur

> **Type** : TO-BE (prolonge SF-12, qui décrit l'API publique livrée)  
> **Statut** : Brouillon. API avancée au lancement (Should) par décision d'Adel du 2026-12-15 (CH-015), visée en vague B2 (février à début mars 2027, peut glisser juste après le lancement) ; applications Zapier et Make en vague C (juillet à septembre 2027, CH-018).  
> **Source de vérité** : Oui (ce qui manque à l'API publique pour Zapier et Make ; applications Zapier et Make)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-15, sur `master` au commit `cfae93f`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-12_api_publique_portail_client.md` (clés, lecture des dossiers, webhooks, EX-API-001 à 006)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (`addon.public_api`)  
- `backend/.../controller/PublicApiV1Controller.java`, `service/WebhookService.java`, `service/WebhookEventService.java`

## 1. En bref

Zapier et Make relient des milliers d'applications sans code : formulaire Facebook ou site web vers Atlas, nouveau dossier vers un tableur, rendez-vous vers un SMS. Ils passent par l'API publique d'Atlas.

**Ce qui existe** (SF-12) : clés d'API par agence, lecture des dossiers (`GET /api/public/v1/dossiers`), abonnement aux webhooks avec livraisons suivies et trois essais, limite de débit par agence (`rate_limit_tier`), le tout derrière l'option `addon.public_api`, coupée par défaut.

**Ce qui manque**, constaté dans le code : on ne peut rien **créer** par l'API (pas de lead, pas de note) ; les événements prévus (`dossier.created`, `dossier.updated`, `dossier.status_changed`, `message.received`, `message.sent`, `appointment.scheduled`, `appointment.updated`, `appointment.cancelled`) sont écrits dans `WebhookEventService` mais **aucun service ne les déclenche** (déduit d'une recherche dans le code : seul l'événement de test part) ; il n'y a ni annonces ni rendez-vous en lecture ; la documentation publique n'est pas publiée (EX-API-006).

Cette spec définit le complément de l'API, puis les applications Atlas publiées sur Zapier et Make.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Administrateur d'agence | `ADMIN` | Crée les clés, relie Atlas dans Zapier ou Make, construit ses automatisations |
| Outil tiers (Zapier, Make, site web de l'agence) | clé d'API | Crée des leads, lit des données, reçoit des événements |
| Équipe Atlas | `SUPER_ADMIN` | Active l'option, publie les applications Zapier et Make, suit les abus |

## 3. Périmètre

**Inclus :**

- Vague B2 : création de leads ; ajout d'une note à un dossier ; lecture des annonces publiées et des rendez-vous ; déclenchement réel des événements ; abonnement et désabonnement programmatiques aux webhooks (attendus par Zapier) ; limites par clé ; documentation publique ; activation de `addon.public_api` par défaut ; retour d'« Accès API » sur la vitrine.
- Vague C : application Atlas sur Zapier (déclencheurs et actions ci-dessous) et sur Make, d'abord en accès sur invitation, puis publiques après la revue de chaque plateforme.

**Exclu :** modification ou suppression de dossiers par l'API (à rediscuter) ; accès aux e-mails et documents des dossiers ; écriture dans les annonces ; OAuth pour les applications tierces (la clé d'API suffit pour Zapier et Make ; OAuth est spécifié à part dans SF-28).

## 4. Exigences et parcours

### API publique (suite de SF-12)

| ID | Exigence | État |
|---|---|---|
| EX-API-007 | `POST /api/public/v1/leads` doit créer un dossier « Nouveau » avec au moins un nom et un téléphone ou un e-mail, une source et, au choix, une annonce, un message et un consentement ; il suit les règles d'attribution de l'agence. | Fait (lot 3.2) |
| EX-API-008 | La création de lead doit être idempotente : la même clé d'idempotence envoyée deux fois en 24 heures ne crée qu'un dossier. | Fait (lot 3.2 : en-tête `Idempotency-Key`) |
| EX-API-009 | Un lead dont le téléphone ou l'e-mail correspond à un dossier ouvert de l'agence doit être ajouté à ce dossier comme nouvelle demande, sans créer de doublon. | Fait (lot 3.2 : la demande devient une note du dossier ouvert) |
| EX-API-010 | `POST /api/public/v1/dossiers/{id}/notes` doit ajouter une note à l'historique du dossier, signée du nom de la clé. | Fait (lot 3.2) |
| EX-API-011 | L'API doit permettre de lire les annonces publiées de l'agence et ses rendez-vous, avec pagination et filtre par date de modification. | Fait (lot 3.3 : `GET /annonces`, `GET /appointments`, `updatedSince`) |
| EX-API-012 | Les événements `dossier.created`, `dossier.status_changed`, `appointment.scheduled`, `appointment.updated`, `appointment.cancelled`, `message.received` et `annonce.published` doivent réellement partir vers les abonnements de l'agence, par la file commune (outbox). | Fait (lot 3.4 : mis en file après le commit, envoyés par `WebhookRetryWorker` toutes les 10 s) |
| EX-API-013 | Un outil tiers doit pouvoir s'abonner et se désabonner à un événement par l'API, avec sa clé (`POST` et `DELETE /api/public/v1/webhooks`). | Fait (lot 3.4 : aussi `GET /webhooks` ; une clé ne voit que les abonnements créés par l'API) |
| EX-API-014 | Chaque clé doit avoir sa propre limite de débit, et chaque réponse doit indiquer la limite et le reste (`X-RateLimit-Limit`, `X-RateLimit-Remaining`, `Retry-After` sur 429). | Fait (lot 3.1) |
| EX-API-015 | Une clé doit pouvoir être limitée en lecture seule ou en lecture et création. | Fait (lot 3.1 : portée contrôlée ; les routes de création arrivent au lot 3.2) |
| EX-API-016 | La documentation de l'API doit être publique, en français, avec un exemple par route et le format de chaque événement (complète EX-API-006). | Fait (lot 3.5 : page publique `/biz/api`, `pages/vitrine/api-doc/` ; en français seulement) |
| EX-API-017 | Une fois l'API prête, `addon.public_api` doit être actif par défaut pour toutes les agences et « Accès API » doit revenir sur la vitrine. | Fait (lot 3.5 : `addon.public_api` retiré de `atlas.features.off-by-default` ; carte « API et webhooks » sur `/biz/integrations`, ligne « Accès API et webhooks » au tableau des tarifs ; Zapier et Make ne sont pas nommés tant que leurs applications n'existent pas) |

### Zapier et Make

| ID | Exigence | État |
|---|---|---|
| EX-ZAP-001 | L'application Atlas sur Zapier doit se relier avec une clé d'API de l'agence, et en vérifier la validité au moment de la connexion. | À faire |
| EX-ZAP-002 | Elle doit offrir les déclencheurs « Nouveau dossier », « Changement de statut d'un dossier », « Nouveau rendez-vous » et « Nouveau message reçu », en webhooks (abonnement automatique, EX-API-013). | À faire |
| EX-ZAP-003 | Elle doit offrir les actions « Créer un lead » et « Ajouter une note », et la recherche « Trouver un dossier par téléphone ou e-mail ». | À faire |
| EX-ZAP-004 | Le module Atlas sur Make doit offrir les mêmes déclencheurs, actions et recherche. | À faire |
| EX-ZAP-005 | Les deux applications doivent être en français et en anglais, avec des modèles prêts (formulaire Facebook vers Atlas, nouveau dossier vers Google Sheets). | À faire |
| EX-ZAP-006 | Paramètres → Intégrations doit présenter Zapier et Make avec un lien vers l'application Atlas et la page des clés d'API. | À faire |

### UC-ZAP1 — L'agence envoie les leads de ses publicités Facebook dans Atlas

- **Déclencheur :** l'administrateur crée un scénario Zapier « Nouveau lead Facebook » vers « Créer un lead dans Atlas ».
- **Préconditions :** `addon.public_api` actif ; une clé d'API en lecture et création.
- **Scénario nominal :** 1. Il relie Atlas dans Zapier avec sa clé. 2. Il associe nom, téléphone, message et consentement du formulaire Facebook aux champs Atlas, avec la source « Facebook ». 3. Chaque nouveau lead crée un dossier attribué selon les règles de l'agence.
- **Variantes et erreurs :** téléphone déjà connu : la demande est ajoutée au dossier existant (EX-API-009). Clé révoquée : Zapier reçoit 401 et prévient l'administrateur. Limite atteinte : 429 avec `Retry-After`, Zapier réessaie.
- **Exigences :** EX-API-007 à 009, 014, EX-ZAP-001, 003.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-API-03 | Une clé ne lit et n'écrit que dans son agence ; un en-tête `X-Org-Id` d'une autre agence est refusé (prolonge R-API-01 et 02 de SF-12). | Filtre de clé d'API |
| R-API-04 | Un lead créé par l'API porte la source donnée par l'appelant, ou `API` par défaut, et le nom de la clé dans l'historique. | Création de lead |
| R-API-05 | Le consentement à la prospection n'est enregistré comme donné que si l'appelant l'envoie explicitement, avec sa date et sa preuve (texte affiché). | Création de lead |
| R-API-06 | Les événements ne contiennent que l'identifiant et les champs utiles ; les données personnelles complètes se lisent par l'API avec la clé. | Événements |
| R-API-07 | Un abonnement dont les livraisons échouent 50 fois de suite est mis en pause et l'administrateur est prévenu. | Livraison des webhooks |

## 6. Modèle de données

Existant : `api_key`, `api_usage`, `webhook_subscription`, `webhook_delivery`, `rate_limit_tier`. Ajouté par `V218__Public_api_keys_and_webhooks.sql` (la portée reste dans la colonne `scopes` existante, `READ` ou `READ,WRITE`) : sur `api_key`, `scopes` (`READ`, `WRITE`) et `requests_per_minute` ; table `api_idempotency` (clé, agence, réponse, 24 heures) ; sur `webhook_subscription`, `created_via` (`UI` ou `API`) et `consecutive_failures`.

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER | SUPER_ADMIN |
|---|---|---|---|---|---|
| Créer, limiter, révoquer une clé | Oui | Non | Non | Non | Oui |
| Abonner un webhook depuis l'écran | Oui | Non | Non | Non | Oui |
| Utiliser l'API | par la clé | par la clé | par la clé | par la clé | par la clé |

## 8. API

| Méthode | Route | Accès | Réponses |
|---|---|---|---|
| `POST` | `/api/public/v1/leads` | clé `WRITE` | 201 nouveau dossier ; 200 ajouté à un dossier existant ; 400 champ manquant ; 409 clé d'idempotence réutilisée avec un autre contenu |
| `POST` | `/api/public/v1/dossiers/{id}/notes` | clé `WRITE` | 201 ; 404 dossier d'une autre agence |
| `GET` | `/api/public/v1/dossiers/search?phone=&email=` | clé `READ` | 200 |
| `GET` | `/api/public/v1/annonces`, `/appointments` | clé `READ` | 200 paginé |
| `POST`, `DELETE` | `/api/public/v1/webhooks`, `/webhooks/{id}` | clé `READ` | 201, 204 |

Toutes : 401 clé invalide, 403 option coupée ou portée insuffisante, 429 limite atteinte.

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| Paramètres → Accès API (existant) | Clés | Portée et limite par clé ; abonnements créés par Zapier ou Make visibles et supprimables |
| `/pro/parametres/integrations` | Cartes Zapier et Make | Lien vers l'application, vers les clés, modèles prêts |
| Vitrine `/biz/integrations` | « Accès API », Zapier, Make | Remis quand l'API est prête (EX-API-017) |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Abonnement mis en pause (R-API-07) | Les `ADMIN` | In-app et e-mail | Non |
| Clé proche de sa limite (80 %) | Les `ADMIN` | In-app | Non |

## 11. Conformité et sécurité

Les clés donnent accès à des données personnelles : affichées une seule fois, stockées hachées, révocables, journalisées par appel (`api_usage`). Les données envoyées à Zapier ou Make sortent d'Atlas sur la décision de l'agence, qui en est responsable ; les conditions d'utilisation de l'API et la politique de confidentialité doivent le dire (relecture du juriste, J2). Les leads entrants portent un consentement seulement s'il est prouvé (R-API-05).

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-API-001 | EX-API-007 | Étant donné une clé `WRITE`, quand on envoie un lead avec nom et téléphone, alors un dossier « Nouveau » de l'agence est créé et attribué. | `PublicApiLeadsBackendE2ETest` (création ; l'attribution passe par `LeadRoutingService`, testé à part) |
| CA-API-002 | EX-API-008 | Étant donné la même clé d'idempotence envoyée deux fois, alors un seul dossier existe. | `PublicApiLeadsBackendE2ETest` |
| CA-API-003 | EX-API-009 | Étant donné un dossier ouvert avec `+212611111111`, quand un lead arrive avec ce numéro, alors la réponse est 200 et aucun dossier n'est créé. | `PublicApiLeadsBackendE2ETest` |
| CA-API-004 | EX-API-012 | Étant donné un abonnement à `dossier.created`, quand un agent crée un dossier dans l'application, alors une livraison part vers l'adresse abonnée. | `PublicApiEventsBackendE2ETest` (livraison mise en file ; dossier enregistré hors écran) |
| CA-API-005 | EX-API-014 | Étant donné une clé limitée à 60 requêtes par minute, quand la 61e arrive, alors la réponse est 429 avec `Retry-After`. | `PublicApiKeyLimitsBackendE2ETest` (clé limitée à 3) |
| CA-API-006 | EX-API-015 | Étant donné une clé `READ`, quand elle crée un lead, alors la réponse est 403. | `PublicApiLeadsBackendE2ETest`, `ApiKeyScopeAndAlertTest` |
| CA-ZAP-001 | EX-ZAP-002, EX-API-013 | Étant donné un scénario Zapier activé sur « Nouveau dossier », alors un abonnement `created_via=API` existe ; désactivé, il disparaît. | Sans test |

## 13. Indicateurs

Agences avec une clé active ; leads créés par l'API par semaine et par source ; scénarios Zapier et Make actifs ; taux d'échec des livraisons.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-API-01 | Avancer l'API publique pour Zapier et Make | Décidé (Should au lancement) | 2026-12-15 | Adel |
| D-API-02 | À quel palier l'API est-elle ouverte ? (question de SF-12) | Tous les paliers, limite plus haute pour Réseau | 2026-12-22 | Adel |
| D-API-03 | Limite de débit par défaut d'une clé | 60 requêtes par minute, 600 pour Réseau ; l'administrateur peut la baisser par clé, jamais la dépasser | 2026-12-22 | Adel |
| D-API-04 | Publier l'application Zapier dans l'annuaire public dès la vague C, ou la garder sur invitation jusqu'à 10 agences utilisatrices ? | Proposition : sur invitation d'abord | — | À décider |
