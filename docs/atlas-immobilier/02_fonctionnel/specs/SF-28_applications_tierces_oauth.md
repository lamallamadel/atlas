# SF-28 Applications tierces et OAuth : une application agit pour un membre ou pour l'agence, sans clé partagée

> **Type** : TO-BE, en partie construit (prolonge SF-20, qui livre l'API publique à clé)  
> **Statut** : Brouillon. Rédigé le 2026-12-22 à la demande d'Adel ; les lots 4.1 à 4.5 sont sur `master` (package `oauthapps/`, migrations V219, V223 et V257), le lot 4.5 « applications privées » (D-OAU-07) depuis le commit `521b98e` (PR #272). Sur 21 exigences : 15 faites, 1 partielle (EX-OAU-021, la page des éditeurs attend les applications publiques), 2 à faire (applications publiques : EX-OAU-002, 004), 3 à décider (extensions d'écran).  
> **Source de vérité** : Oui (applications tierces, autorisation OAuth 2.0 de l'API publique, extensions d'écran)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-28, sur `master` au commit `521b98e` (tests backend et frontend ; sans Keycloak lancé)  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-20_api_publique_zapier_make.md` (routes, portées `READ` / `WRITE`, limites, événements)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-15_socle_integrations.md` (Atlas client OAuth de Google, Microsoft, Odoo : le sens inverse)  
- `docs/PLAN_AUTH_ONBOARDING.md`, `infra/keycloak/` (serveur d'identité)  
- `backend/.../filter/ApiKeyAuthenticationFilter.java`, `publicapi/`

## 1. En bref

Aujourd'hui, un outil qui appelle Atlas a une seule façon de s'identifier : une **clé d'API** créée par l'administrateur de l'agence (SF-20). C'est la bonne solution pour un script de l'agence ou un formulaire de son site. Elle ne suffit pas dans trois cas :

| Cas | Ce qui manque avec une clé |
|---|---|
| **Une application d'éditeur agit au nom d'un membre** (outil de signature, application mobile d'un partenaire, Zapier en application publique) | La clé vaut pour toute l'agence : elle ignore qui agit, ses droits (« mes dossiers ») et son départ de l'agence. L'administrateur doit la copier dans l'outil de l'éditeur. |
| **Un serveur d'éditeur échange avec l'agence sans utilisateur** (synchronisation nocturne, logiciel de gestion locative) | Une clé ne se renouvelle pas toute seule, ne dit pas quelle application l'utilise et ne se distingue pas d'un script interne. |
| **Une application s'affiche dans l'écran d'Atlas** (bouton sur la fiche dossier, panneau) | Rien ne le permet. |

Le standard pour les deux premiers cas est **OAuth 2.0** : *Authorization Code* avec PKCE quand un membre donne son accord, *Client Credentials* quand l'agence autorise un serveur. Le troisième cas, les **extensions d'écran**, est un produit à part, traité ici en deux temps (§ 4.4).

**Ce qui existe et sert de base** :
- l'API publique `/api/public/v1/**`, ses routes, ses événements et ses limites (SF-20) ;
- Keycloak, qui sait déjà délivrer des jetons OAuth 2.0 et OIDC aux membres ;
- le socle des intégrations (SF-15), mais **dans l'autre sens** : il fait d'Atlas le client de Google, Microsoft et Odoo. Il ne sert pas ici, sauf comme modèle d'écran (« Mes connexions », « Agence »).

**Ce qui n'existe pas**, constaté dans le code le 2026-12-22 :
- aucun registre d'applications tierces ;
- aucun écran de consentement « L'application X veut accéder à… » ;
- aucun jeton d'application accepté par `/api/public/v1/**`. `ApiKeyAuthenticationFilter` lit `X-API-Key`, ou `Authorization: Bearer`, mais n'y accepte que la même clé d'API.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Éditeur d'application | Compte éditeur (nouveau, hors agence) | Déclare son application, ses adresses de retour et les portées voulues ; reçoit ses identifiants |
| Membre d'agence | `ADMIN`, `MANAGER`, `AGENT`, `ACCOUNTANT` | Autorise une application à agir en son nom ; voit et retire ses autorisations |
| Administrateur d'agence | `ADMIN` | Choisit les applications permises aux membres ; autorise une application serveur pour l'agence ; retire n'importe quelle autorisation de l'agence |
| Application tierce | Client OAuth | Obtient des jetons, appelle l'API publique, s'abonne aux événements |
| Équipe Atlas | `SUPER_ADMIN`, `MODERATOR` | Valide les applications publiques, les suspend, suit les abus |

## 3. Périmètre

**Inclus (phase 1) :**
- registre des applications : applications **privées** d'une agence (créées par son administrateur) et applications **publiques** d'éditeurs, validées par l'équipe Atlas ;
- *Authorization Code* avec PKCE obligatoire, jeton de rafraîchissement, consentement en français ;
- *Client Credentials* pour une application autorisée par l'administrateur d'une agence ;
- portées fines, alignées sur les routes de SF-20 ;
- jetons acceptés par toutes les routes `/api/public/v1/**`, à côté des clés d'API, qui restent ;
- écrans « Applications autorisées » (membre et agence), console de l'équipe Atlas, page de documentation pour les éditeurs ;
- abonnements aux événements rattachés à une autorisation, et supprimés avec elle.

**Inclus (phase 2, à décider, D-OAU-05) :** extensions d'écran, en commençant par des **liens d'application** sur la fiche dossier (§ 4.4).

**Exclu :**
- *Implicit grant* et *Resource Owner Password* : interdits par les bonnes pratiques actuelles (OAuth 2.0 Security BCP) ;
- *Device code* ;
- enregistrement dynamique des clients (RFC 7591) ;
- applications qui s'exécutent dans Atlas, comme un code tiers chargé dans la page ou des panneaux en iframe : à rediscuter après la phase 2 ;
- facturation des éditeurs et annuaire public payant ;
- accès aux routes internes `/api/v1/**` : une application ne passe que par l'API publique.

## 4. Exigences et parcours

### 4.1 Registre des applications

| ID | Exigence | État |
|---|---|---|
| EX-OAU-001 | L'administrateur d'une agence doit pouvoir créer une **application privée** (nom, description, adresses de retour, portées). Elle n'est utilisable que dans son agence, sans validation par Atlas. | Fait (lot 4.1) : `/api/v1/developer/oauth-apps`, client Keycloak créé par Atlas |
| EX-OAU-002 | Un **éditeur** doit pouvoir déclarer une application publique (nom, logo, site, contact, politique de confidentialité, adresses de retour, portées demandées, justification de chaque portée). Elle reste « en revue » et n'est autorisable que par ses testeurs (5 agences au plus) tant que l'équipe Atlas ne l'a pas validée. | À faire |
| EX-OAU-003 | L'identifiant client est public ; le **secret** n'est montré qu'une fois, stocké haché, et peut être renouvelé, l'ancien restant valable 24 h au plus pour permettre la bascule. | Fait (lots 4.1 et 4.5) : secret montré une fois ; après un nouveau, l'ancien vaut encore 24 h (attributs `client.secret.rotated*` de Keycloak, lus par son authentification de client depuis la version 19), sauf si l'administrateur le coupe (« Remplacer et couper l'ancien », `DELETE …/secret/previous`). Atlas ne garde que la date de fin (`oauth_app.previous_secret_until`). Réserve : le secret vit dans Keycloak, qui le garde tel quel, pas haché |
| EX-OAU-004 | L'équipe Atlas doit pouvoir valider, refuser (avec motif) ou **suspendre** une application publique. Une suspension refuse aussitôt tous ses jetons dans toutes les agences, sans effacer les autorisations : la levée de la suspension les rend valables à nouveau. | À faire |

### 4.2 Une application agit au nom d'un membre (*Authorization Code*)

| ID | Exigence | État |
|---|---|---|
| EX-OAU-005 | L'application redirige le membre vers Atlas avec `client_id`, `redirect_uri`, `scope`, `state` et un défi PKCE (`S256`). Atlas refuse toute demande sans PKCE, ou dont l'adresse de retour ne correspond pas exactement à une adresse déclarée en https (`http://localhost` seulement pour une application privée en développement). | Fait par Keycloak (lot 4.2) : PKCE S256 imposé sur chaque client, adresses de retour exactes |
| EX-OAU-006 | Le membre se connecte à Atlas (connexion habituelle, double authentification comprise), puis voit un **écran de consentement** en français : nom et logo de l'application, éditeur, « Vérifiée par Atlas » ou « Application privée de votre agence », la liste des portées en phrases simples, et les boutons « Autoriser » et « Refuser ». | Fait (lots 4.4 et 4.5) : écran de consentement de Keycloak avec le thème Atlas (`login-oauth-grant.ftl`, copie de celui de Keycloak 24.0.5), portées en phrases traduites (fr, ar, en), mention « Application privée de votre agence, nom de l'agence » lue dans l'attribut `atlas.private.agency` du client ; une application privée n'a ni logo ni éditeur autre que l'agence. Texte arabe à faire relire |
| EX-OAU-007 | Le jeton obtenu agit **comme le membre** : ses droits Atlas s'appliquent (rôle, « mes dossiers », comptable confiné), **et** seulement dans les portées accordées. Une portée accordée ne donne jamais plus que ce que le membre peut faire à l'écran. | Fait (lot 4.2) : rôle et « mes dossiers » du membre ∩ portées ; un comptable seul est refusé (403 `OAUTH_ROLE_REFUSED`) |
| EX-OAU-008 | Une nouvelle demande avec des portées déjà accordées ne redemande pas l'accord ; une portée nouvelle le redemande, pour elle seule. | Fait par Keycloak : vérifié dans son code 24.0.5 (`AuthenticationManager.getClientScopesToApproveOnConsentScreen` ne montre que les portées pas encore accordées) ; pas encore essayé sur un Keycloak lancé |
| EX-OAU-009 | L'administrateur choisit si les membres peuvent autoriser **toute application vérifiée**, **seulement celles qu'il a permises**, ou **aucune** (par défaut : seulement celles qu'il a permises). | Fait pour les applications privées (lot 4.5) : `OAuthMemberAccess`, politique `ALLOWED_ONLY` (par défaut) ou `NONE` (`/api/v1/developer/oauth-policy`), application permise une à une (`/oauth-policy/apps/{id}`). L'administrateur autorise toujours en son nom. Un premier accord non permis est refusé (403 `OAUTH_APP_NOT_ALLOWED`, consentement retiré chez Keycloak) et les administrateurs reçoivent la demande ; retirer la permission suspend les accords déjà donnés sans les effacer. « Toute application vérifiée » viendra avec les applications publiques. L'écran d'accord prévient le membre (attribut `atlas.members.allowed`) mais ne peut pas bloquer le bouton : le refus est fait par l'API |
| EX-OAU-010 | Quand un membre quitte l'agence ou est désactivé, ses autorisations sont retirées dans l'heure et ses jetons refusés aussitôt. | Fait (lot 4.3) : tout de suite depuis l'écran Équipe, dans l'heure sinon (`OAuthGrantMaintenance`) ; ses jetons d'avant le retrait sont refusés aussitôt |

### 4.3 Un serveur agit pour l'agence (*Client Credentials*)

| ID | Exigence | État |
|---|---|---|
| EX-OAU-011 | Seul l'administrateur peut autoriser une application à agir **pour l'agence** sans membre : il choisit les portées, Atlas lui montre le même écran de consentement, puis l'application obtient ses jetons avec son identifiant et son secret. | Fait (lots 4.3 et 4.5) : l'administrateur choisit les portées de l'accès pour l'agence à la création (`agencyScopes`, liste vide = pas d'accès) et les change ensuite (`POST …/agency-access` avec `scopes`, prises parmi celles de l'application) ; le jeton d'agence n'a que ces portées. Le choix se fait dans l'écran *Applications* d'Atlas, pas sur l'écran d'accord de Keycloak (il n'y en a pas en mode serveur à serveur) |
| EX-OAU-012 | Un jeton d'agence a les droits d'une clé d'API des mêmes portées (SF-20) : il voit toute l'agence. Une application privée n'agit que pour son agence ; une application publique reçoit un jeton par agence qui l'a autorisée et doit nommer l'agence voulue (paramètre `organization` lors de la demande de jeton, refusé si elle n'a pas d'autorisation). | Fait (lot 4.2) pour les applications privées : jeton du compte de service = toute l'agence ; un membre d'une autre agence est refusé (403 `OAUTH_APP_OTHER_AGENCY`) |
| EX-OAU-013 | Les écritures d'un jeton d'agence sont signées « Application « nom » » dans l'historique, celles d'un jeton de membre « nom du membre via « application » ». | Fait (lot 4.2) |

### 4.4 Extensions d'écran (phase 2, D-OAU-05)

| ID | Exigence | État |
|---|---|---|
| EX-OAU-014 | Une application autorisée peut déclarer des **liens d'application** : un libellé et une adresse https, montrés comme bouton sur la fiche dossier (ou une fiche annonce). Le clic ouvre l'application dans un nouvel onglet avec l'identifiant de l'objet et un jeton de contexte signé, valable 5 minutes, que l'application vérifie et échange contre l'objet par l'API. Aucun code tiers ne s'exécute dans Atlas. | À décider |
| EX-OAU-015 | L'administrateur voit les liens de chaque application et peut les masquer sans retirer l'autorisation. | À décider |
| EX-OAU-016 | Les panneaux intégrés (iframe dans la fiche dossier) ne sont pas proposés tant qu'une étude de sécurité n'a pas fixé leurs règles (isolation, `sandbox`, politique de contenu, échanges de messages, accessibilité). | À décider |

### 4.5 Retirer, suivre, limiter

| ID | Exigence | État |
|---|---|---|
| EX-OAU-017 | Chaque membre voit, dans *Paramètres → Compte → Applications autorisées*, les applications qui agissent en son nom (portées, date d'accord, dernière utilisation) et peut retirer une autorisation. | Fait (lots 4.3-4.4) : écran *Paramètres → Compte → Applications autorisées* |
| EX-OAU-018 | L'administrateur voit toutes les autorisations de l'agence (par membre et pour l'agence) dans *Paramètres → Plateforme → Accès API*, à côté des clés, et peut en retirer chacune. | Fait (lots 4.3-4.4) : *Paramètres → Plateforme → Applications*, membre nommé par l'annuaire de l'équipe |
| EX-OAU-019 | Retirer une autorisation refuse aussitôt ses jetons, révoque ses jetons de rafraîchissement et supprime ses abonnements aux événements. | Fait (lot 4.3) : jetons refusés, accord retiré chez Keycloak après validation, abonnements supprimés |
| EX-OAU-020 | Chaque appel par jeton est compté dans `api_usage` avec l'application (et le membre s'il y en a un), comme les appels par clé ; la limite par minute s'applique par application et par agence, 60 par défaut, 600 au palier Réseau (D-API-03). | Fait (lots 4.2 et 4.5) : compté par application et par membre (`api_usage.subject`, vide pour un jeton d'agence), montré par autorisation (« appels sur 30 jours ») ; limite par application et par agence = plafond d'une clé (60, 600 au palier Réseau, `ApiKeyLimits.ceiling`) |
| EX-OAU-021 | Les routes et les événements de l'API publique sont les mêmes avec une clé ou un jeton ; la documentation `/biz/api` décrit les deux, et une page pour les éditeurs explique l'inscription, le parcours OAuth et la revue. | Partiel : `/biz/api` donne la portée de chaque route, les erreurs propres aux jetons et, depuis le lot 4.5, le pas à pas d'une application privée (PKCE, échange du code, renouvellement, mode serveur à serveur ; `OAUTH_STEPS` dans `pages/vitrine/api-doc/api-doc.content.ts`). La page des éditeurs (inscription, revue) viendra avec les applications publiques |

### UC-OAU1 — Un agent relie son application de signature

1. L'agent clique sur « Connecter Atlas » dans l'application de l'éditeur.
2. Il arrive sur Atlas, se connecte et lit : « SignePro (vérifiée par Atlas) souhaite : lire vos dossiers ; ajouter des notes à vos dossiers ».
3. Il clique sur « Autoriser » et revient dans SignePro, qui lit ses dossiers et y note les signatures.
4. Si l'agence a choisi « seulement les applications permises » et que SignePro ne l'est pas, l'écran dit : « Votre administrateur n'a pas encore permis cette application », et propose de la lui demander.
5. Quand l'agent quitte l'agence, SignePro reçoit 401 au prochain appel.

### UC-OAU2 — Un logiciel de gestion locative synchronise les annonces de l'agence

1. L'administrateur ouvre le lien d'autorisation fourni par l'éditeur, choisit l'agence et accepte « lire les annonces publiées ; recevoir les événements ».
2. Le serveur de l'éditeur demande un jeton avec son identifiant, son secret et l'agence, toutes les heures.
3. Il lit `GET /api/public/v1/annonces?updatedSince=…` et s'abonne à `annonce.published`.
4. L'administrateur retire l'autorisation : l'abonnement disparaît et le jeton suivant est refusé.

```mermaid
sequenceDiagram
    participant M as Membre
    participant A as Application tierce
    participant S as Serveur d'autorisation (Atlas)
    participant P as API publique Atlas
    A->>M: Lien « Connecter Atlas » (state, défi PKCE)
    M->>S: Connexion + écran de consentement
    S->>S: Contrôle : application permise par l'agence, portées
    S-->>A: Code d'autorisation (adresse de retour exacte)
    A->>S: Code + vérificateur PKCE + secret
    S-->>A: Jeton d'accès (15 min) + jeton de rafraîchissement
    A->>P: Appel avec Authorization: Bearer
    P->>P: Jeton valide, autorisation active, droits du membre ∩ portées
    P-->>A: Réponse
```

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-OAU-01 | Un jeton n'est valable que dans **une** agence : celle du membre qui a donné son accord, ou celle qui a autorisé l'application serveur. Un `X-Org-Id` d'une autre agence est refusé (comme R-API-03). | Serveur de ressources |
| R-OAU-02 | Droits d'un jeton de membre = droits du membre à l'instant de l'appel **∩** portées accordées. Un membre rétrogradé ou passé en « mes dossiers » voit ses jetons rétrécir sans nouvel accord. | Serveur de ressources |
| R-OAU-03 | PKCE `S256` est obligatoire pour toute application, même confidentielle ; `state` est obligatoire ; l'adresse de retour est comparée caractère pour caractère. | Serveur d'autorisation |
| R-OAU-04 | Jeton d'accès : 15 minutes. Jeton de rafraîchissement : 30 jours, **à usage unique** (rotation) ; le réemploi d'un jeton déjà utilisé révoque toute l'autorisation (signe de vol). | Serveur d'autorisation |
| R-OAU-05 | Une autorisation non utilisée pendant 90 jours expire ; l'application doit redemander l'accord. | Tâche planifiée |
| R-OAU-06 | Une application publique non validée n'est autorisable que par ses agences testeuses ; une application suspendue ne reçoit plus de jeton et ses jetons en cours sont refusés. | Serveur d'autorisation, serveur de ressources |
| R-OAU-07 | Une agence en lecture seule faute d'abonnement refuse les écritures des jetons (402), comme pour les clés. Une agence suspendue par Atlas refuse tout (403 `ORG_SUSPENDED`). | Serveur de ressources |
| R-OAU-08 | Les événements reçus par une application ne contiennent que ce que ses portées lui permettent de lire (R-API-06 s'applique en plus) : `dossiers.read` pour `dossier.*` et `message.received`, `appointments.read` pour `appointment.*`, `annonces.read` pour `annonce.published`, à l'abonnement et à chaque livraison. | `ApiEvent.scopeOf`, `WebhookService.enqueue` |
| R-OAU-09 | Les portées `*.write` exigent que l'agence ne soit pas en lecture seule au moment de l'accord ; l'écran le dit au lieu de laisser échouer les appels. | Écran de consentement |

## 6. Modèle de données

Nouvelles tables (noms indicatifs, migration à partir de la prochaine version libre, V219 au 2026-12-22) :

| Table | Rôle | Champs principaux |
|---|---|---|
| `oauth_app` | Application déclarée | `client_id` (public, unique), `secret_hash`, `previous_secret_hash` + `previous_secret_until`, `kind` (`PRIVATE` / `PUBLIC`), `owner_org_id` (application privée) ou `publisher_id`, `name`, `logo`, `homepage`, `privacy_url`, `redirect_uris` (JSON), `requested_scopes`, `status` (`DRAFT`, `IN_REVIEW`, `APPROVED`, `REJECTED`, `SUSPENDED`), `review_note` |
| `oauth_publisher` | Compte éditeur | identité, contact, adresse e-mail vérifiée |
| `oauth_app_tester` | Agences testeuses d'une application en revue | `app_id`, `org_id` |
| `oauth_org_policy` | Choix de l'agence | `org_id`, `member_policy` (`ANY_VERIFIED`, `ALLOWED_ONLY`, `NONE`) |
| `oauth_org_allowed_app` | Applications permises aux membres | `org_id`, `app_id`, `allowed_by`, `allowed_at` |
| `oauth_grant` | Autorisation donnée | `org_id`, `app_id`, `subject` (membre) ou nul pour l'agence, `scopes`, `granted_by`, `granted_at`, `last_used_at`, `revoked_at`, `revoked_by`, `revoke_reason` |
| `oauth_refresh_token` | Jetons de rafraîchissement (si Atlas les tient, D-OAU-01) | `grant_id`, `token_hash`, `family_id`, `used_at`, `expires_at` |
| `oauth_app_link` | Liens d'application (phase 2) | `app_id`, `placement` (`DOSSIER`, `ANNONCE`), `label`, `url` |

**Construit au lot 4.5 (`V257__Oauth_private_apps_policy.sql`)** : `oauth_org_policy` (`org_id` unique, `member_policy`), `oauth_org_allowed_app` (`org_id`, `app_id`, `allowed_by`, `allowed_at` ; les applications actives d'avant la migration y sont inscrites, pour ne rien changer chez qui s'en sert), `oauth_app.previous_secret_until`, `api_usage.subject`. Les deux tables portent `orgIdFilter`.

Tables existantes touchées : `api_usage` (colonnes `oauth_app_id`, `subject`), `webhook_subscription` (`oauth_grant_id`, supprimé avec l'autorisation), `api_idempotency` (clé rattachée à l'application ou à la clé).

`oauth_grant` porte `org_id` et le filtre `orgIdFilter` ; `oauth_app` et `oauth_publisher` sont des données de plateforme, à inscrire dans `security/UnfilteredEntities`.

**Construit au lot 4.2 (jetons sur l'API publique)** : Keycloak valide le jeton (signature, durée) ; `OAuthCallerResolver` le reconnaît à son `azp` (`atlas-app-…`), vérifie l'application (active, `app_org_id`), le membre (même agence, rôle d'agence) ou le compte de service (agence), puis l'accord : le premier appel après le consentement crée la ligne `oauth_grant` ; un accord retiré refuse les jetons émis avant le retrait (401 `OAUTH_GRANT_REVOKED`). Chaque route de l'API publique déclare sa portée (`@RequiresOAuthScope`) ; une route sans portée reste aux clés d'API. Les droits du membre (« mes dossiers ») s'appliquent par le même intercepteur que l'écran. La rotation des jetons de renouvellement est déjà réglée pour tout le realm (`revokeRefreshToken`) ; le jeton d'accès d'une application dure 15 minutes (attribut du client).

**Construit au lot 4.1 (`V219__Oauth_applications.sql`, paquet `oauthapps/`)** : avec Keycloak comme serveur d'autorisation (D-OAU-01), `oauth_app` ne garde ni secret ni empreinte (le secret vit dans Keycloak) : `org_id`, `client_id`, `name`, `description`, `redirect_uris` (une par ligne), `scopes`, `status` (`ACTIVE`, `DELETED`), `secret_rotated_at`. Elle est sans filtre d'agence (recherche par `client_id` au jeton, agence comparée par `OAuthAppService`). `oauth_grant` est construite telle que ci-dessus, sans `granted_by`. `api_usage.oauth_app_id` et `webhook_subscription.oauth_grant_id` sont ajoutées ; `oauth_refresh_token` n'existe pas (Keycloak tient les jetons). Les tables des applications publiques (`oauth_publisher`, `oauth_app_tester`, politique d'agence) viendront avec elles.

## 7. Rôles et droits

| Action | Membre | `ADMIN` | Équipe Atlas |
|---|---|---|---|
| Autoriser une application en son nom | Oui, si l'agence le permet | Oui | — |
| Autoriser une application pour l'agence | Non | Oui | — |
| Créer une application privée | Non | Oui | — |
| Choisir la politique de l'agence, permettre une application | Non | Oui (le `MANAGER` lit) | — |
| Voir et retirer ses autorisations | Oui | Oui (toutes celles de l'agence) | — |
| Valider, refuser, suspendre une application publique | — | — | `SUPER_ADMIN` (avec `@PlatformAction`) ; `MODERATOR` lit la file de revue |

## 8. API

Serveur d'autorisation (adresses indicatives, selon D-OAU-01) :

| Méthode | Route | Rôle |
|---|---|---|
| `GET` | `/oauth/authorize` | Début du parcours *Authorization Code* (connexion, consentement) |
| `POST` | `/oauth/token` | Code → jetons ; rafraîchissement ; *Client Credentials* (avec `organization`) |
| `POST` | `/oauth/revoke` | Révocation d'un jeton par l'application (RFC 7009) |
| `GET` | `/.well-known/oauth-authorization-server` | Métadonnées (RFC 8414) |

Atlas, pour les agences et la plateforme :

| Méthode | Route | Accès |
|---|---|---|
| `GET`, `POST`, `PATCH` | `/api/v1/developer/oauth-apps` (applications privées) | `ADMIN` |
| `POST` | `/api/v1/developer/oauth-apps/{id}/secret` (renouveler) | `ADMIN` |
| `DELETE` | `/api/v1/developer/oauth-apps/{id}/secret/previous` (couper l'ancien secret ; `POST …/secret?keepPrevious=false` le coupe en même temps) | `ADMIN` |
| `POST` | `/api/v1/developer/oauth-apps/{id}/agency-access` (`{scopes}` facultatif) | `ADMIN` |
| `GET`, `PUT` | `/api/v1/developer/oauth-policy`, `PUT /oauth-policy/apps/{appId}` (`{allowed}`) | `ADMIN` (`MANAGER` lit la politique) |
| `GET`, `DELETE` | `/api/v1/developer/oauth-grants`, `/oauth-grants/{id}` | `ADMIN` (toute l'agence) |
| `GET`, `DELETE` | `/api/v1/me/oauth-grants`, `/me/oauth-grants/{id}` | le membre (les siennes) |
| `GET`, `POST` | `/api/v1/admin/oauth-apps`, `/{id}/approve|reject|suspend|resume` | `SUPER_ADMIN`, `@PlatformAction` |
| `GET`, `POST`, `PATCH` | `/api/v1/publishers/apps` (espace éditeur) | compte éditeur |

Serveur de ressources : toutes les routes `/api/public/v1/**` de SF-20 acceptent `Authorization: Bearer <jeton OAuth>` en plus de `X-API-Key`.

Portées (à figer avec D-OAU-03) :

| Portée | Donne | Routes SF-20 |
|---|---|---|
| `dossiers.read` | Lire et chercher les dossiers | `GET /dossiers`, `/dossiers/{id}`, `/dossiers/search` |
| `dossiers.write` | Créer des leads, ajouter des notes | `POST /leads`, `/dossiers/{id}/notes` |
| `annonces.read` | Lire les annonces publiées | `GET /annonces` |
| `appointments.read` | Lire les rendez-vous | `GET /appointments` |
| `webhooks.manage` | S'abonner aux événements permis par les autres portées | `POST`, `GET`, `DELETE /webhooks` |
| `offline_access` | Recevoir un jeton de rafraîchissement | — |

## 9. Écrans

| Écran | Contenu |
|---|---|
| Consentement (serveur d'autorisation, thème Atlas, français et arabe) | Application, éditeur, mention « Vérifiée par Atlas » ou « Application privée de votre agence », portées en phrases, agence concernée, « Autoriser » / « Refuser » ; refus clair si l'agence ne permet pas l'application ; WCAG 2.1 AA |
| *Paramètres → Compte → Applications autorisées* | Les autorisations du membre, dernière utilisation, « Retirer » |
| *Paramètres → Plateforme → Accès API* | Nouvel onglet « Applications » : politique de l'agence, applications permises, applications privées (créer, renouveler le secret), toutes les autorisations de l'agence |
| Console *Plateforme → Applications* | File de revue, fiche d'application (portées justifiées, testeurs), valider / refuser / suspendre, journal |
| Espace éditeur | Inscription, déclaration, testeurs, état de la revue, identifiants |
| Vitrine `/biz/api` et page éditeurs | Parcours OAuth, portées, exemples, règles de revue |

## 10. Notifications

| Événement | Destinataires | Canal |
|---|---|---|
| Nouvelle autorisation au nom d'un membre | Le membre | In-app et e-mail (« SignePro peut maintenant… ») |
| Autorisation pour l'agence | Les `ADMIN` | In-app et e-mail |
| Un membre demande une application non permise | Les `ADMIN` | In-app |
| Application suspendue par Atlas | Les `ADMIN` des agences qui l'utilisent, l'éditeur | In-app et e-mail |
| Réemploi d'un jeton de rafraîchissement (autorisation révoquée) | Le membre ou les `ADMIN`, l'éditeur | E-mail |
| Application validée ou refusée | L'éditeur | E-mail |

## 11. Conformité et sécurité

- **Données personnelles** : une autorisation fait sortir des données de clients vers un éditeur. L'écran de consentement doit le dire. L'éditeur s'engage par les conditions des éditeurs (relecture du juriste, J2), et sa politique de confidentialité est obligatoire pour une application publique. La déclaration CNDP doit couvrir ce transfert.
- **Secrets et jetons** : secrets et jetons de rafraîchissement stockés hachés, jamais journalisés ni renvoyés. Le jeton d'accès n'apparaît pas dans `api_usage`.
- **Contrôles** : PKCE, `state`, comparaison exacte des adresses de retour, pas de jeton dans une adresse, protection contre l'intégration de l'écran de consentement dans une autre page (`frame-ancestors 'none'`).
- **Isolation** : `TenantIsolationSweepBackendE2ETest` étendu aux jetons, et un test pour chaque portée et chaque rôle.
- **Keycloak de production** : si Keycloak sert de serveur d'autorisation (D-OAU-01), ses données doivent d'abord quitter le conteneur. Aujourd'hui, elles vivent en H2 dans le conteneur : lancer `infra/scripts/keycloak-data-to-volume.sh` avant tout, sinon une recréation effacerait aussi les applications et les autorisations.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-OAU-001 | EX-OAU-005 | Étant donné une demande sans défi PKCE, ou avec une adresse de retour non déclarée, alors Atlas refuse sans montrer l'écran de consentement. | Sans test |
| CA-OAU-002 | EX-OAU-007, R-OAU-02 | Étant donné un agent en « mes dossiers » qui autorise `dossiers.read`, quand l'application lit un dossier d'un autre agent, alors la réponse est 404. | `PublicApiOAuthBackendE2ETest` |
| CA-OAU-003 | EX-OAU-009 | Étant donné une agence en « seulement les applications permises », quand un membre autorise une application non permise, alors l'accord est refusé et les `ADMIN` reçoivent la demande. | `OAuthPrivateAppsBackendE2ETest` |
| CA-OAU-004 | EX-OAU-010 | Étant donné un membre désactivé, quand son application appelle l'API, alors la réponse est 401. | Sans test |
| CA-OAU-005 | EX-OAU-012, R-OAU-01 | Étant donné une application publique autorisée par l'agence A seulement, quand elle demande un jeton pour l'agence B, alors la demande est refusée. | Sans test |
| CA-OAU-006 | EX-OAU-019 | Étant donné une autorisation avec un abonnement à `dossier.created`, quand l'administrateur la retire, alors le jeton est refusé et l'abonnement n'existe plus. | `OAuthGrantBackendE2ETest` |
| CA-OAU-007 | R-OAU-04 | Étant donné un jeton de rafraîchissement déjà utilisé, quand il est présenté de nouveau, alors toute l'autorisation est révoquée. | Sans test |
| CA-OAU-008 | EX-OAU-004 | Étant donné une application suspendue par Atlas, alors ses jetons en cours sont refusés ; levée la suspension, ils sont acceptés de nouveau tant qu'ils n'ont pas expiré. | Sans test |
| CA-OAU-009 | EX-OAU-013 | Étant donné un jeton d'agence qui crée un lead, alors l'historique du dossier indique « Application « nom » ». | `PublicApiOAuthBackendE2ETest` |
| CA-OAU-010 | EX-OAU-003 | Étant donné un nouveau secret, alors l'ancien vaut encore 24 h, sauf si l'administrateur le coupe. | `OAuthPrivateAppsBackendE2ETest`, `KeycloakOAuthClientDirectoryTest` (pas sur un Keycloak lancé) |
| CA-OAU-011 | EX-OAU-011 | Étant donné un accès pour l'agence limité à `dossiers.read`, quand son jeton crée un lead, alors la réponse est 403 `OAUTH_SCOPE_REQUIRED`. | `OAuthPrivateAppsBackendE2ETest` |

## 13. Indicateurs

Applications privées et publiques actives ; autorisations par agence (membre, agence) ; part des appels par jeton face aux clés ; demandes refusées par la politique de l'agence ; révocations par réemploi d'un jeton ; délai de revue des applications publiques.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-OAU-01 | Qui délivre les jetons ? (a) **Keycloak**, déjà serveur d'identité : connexion, double authentification et thème déjà là ; Atlas garde le registre, les politiques d'agence et les autorisations, et le serveur de ressources vérifie à chaque appel que l'autorisation est active. (b) **Spring Authorization Server** dans le backend : contrôle complet du lien à l'agence et de l'écran, mais un composant de sécurité de plus à maintenir. | **Keycloak** délivre les jetons ; Atlas garde le registre et les autorisations | 2026-12-22 | Adel |
| D-OAU-02 | Applications publiques dès la phase 1, ou seulement les applications privées d'agence d'abord ? | Applications privées d’agence d’abord ; publiques ensuite | 2026-12-22 | Adel |
| D-OAU-03 | Liste et noms définitifs des portées (§ 8) ; faut-il séparer `leads.write` et `notes.write` ? | Appliquée par défaut (lot 4.1) : les six portées du § 8, modifiables | 2026-12-22 | — |
| D-OAU-04 | Politique par défaut d'une agence pour ses membres | « Seulement les applications permises » par l'administrateur (EX-OAU-009). Appliqué au lot 4.5 : une application créée n'est pas permise aux membres tant que l'administrateur ne coche pas « Les membres peuvent l'autoriser » | 2026-12-28 | Adel |
| D-OAU-05 | Extensions d'écran : liens d'application en phase 2, panneaux intégrés plus tard ou jamais ? | Plus tard : OAuth sur l’API publique d’abord, liens en phase 2, panneaux après une étude de sécurité | 2026-12-22 | Adel |
| D-OAU-06 | L'application Zapier (SF-20, vague C) passe-t-elle par OAuth plutôt que par une clé ? Zapier recommande OAuth pour une application publique. | Clé d'API tant que l'application Zapier est sur invitation (D-API-04), OAuth à son entrée dans l'annuaire public de Zapier | 2026-12-28 | Adel |
| D-OAU-07 | Priorité et vague | Finir d'abord les applications privées : les six exigences partielles (EX-OAU-003, 006, 008, 011, 020, 021) et le réglage par défaut (EX-OAU-009). Les applications publiques (EX-OAU-002, 004) viennent ensuite | 2026-12-28 | Adel |
| D-OAU-08 | Durées : jeton d'accès 15 min, rafraîchissement 30 jours, expiration d'une autorisation inutilisée à 90 jours | Appliquée par défaut, réglée dans Keycloak au lot 4.2 | 2026-12-22 | — |
