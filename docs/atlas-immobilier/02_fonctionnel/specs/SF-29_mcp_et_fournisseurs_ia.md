# SF-29 Connexion MCP et fournisseurs d'IA : piloter Atlas depuis Claude ou ChatGPT, choisir le modèle qui sert Atlas IA

> **Type** : AS-IS (prolonge SF-10 et SF-28)  
> **Statut** : Fournisseurs d'IA (§ 4.3) et connexion MCP (§ 4.1, 4.2) fusionnés sur `master` (packages `mcp/` et `llm/`, migration V222) : les 18 exigences sont faites. Restent les essais avec de vrais comptes Claude et ChatGPT et une vraie clé. Rédigé le 2026-12-22 à la demande d'Adel.  
> **Source de vérité** : Oui (serveur MCP d'Atlas, fournisseurs de modèles de langage par agence et par plateforme)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-27, sur `master` au commit `c9013640` (lecture du code, sans lancer l'application)  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-28_applications_tierces_oauth.md` (applications OAuth, autorisations, retrait) : dans `master`
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-10_assistants_ia.md` (fonctions IA, garde-fous)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-20_api_publique_zapier_make.md` (routes et portées de l'API publique)
- `docs/adr/0009-brain-et-ml-service-en-python.md` (service `brain`)

## 1. En bref

Deux besoins, traités séparément parce qu'ils ne dépendent pas des mêmes choses :

1. **Piloter Atlas depuis un assistant externe.** Un membre d'agence connecte Claude (Desktop, web, Claude Code) ou ChatGPT à Atlas. Il demande « mes relances du jour » ou « crée une tâche pour Ahmed demain », et l'assistant répond avec les données de son agence. Le modèle est payé par l'abonnement de l'utilisateur chez Anthropic ou OpenAI, pas par Atlas. Atlas expose un **serveur MCP** (Model Context Protocol) ; c'est lui qui applique les droits.
2. **Choisir le fournisseur de modèle qui sert Atlas IA.** Aujourd'hui, le service `brain` lit ses clés et sa configuration dans son environnement, et la plateforme décide seule. Cette spec ajoute un réglage par défaut au niveau plateforme, que l'agence peut remplacer par sa propre clé.

Les deux ne se confondent pas : la première fait entrer des assistants externes dans Atlas, la seconde fait sortir les données d'Atlas vers un fournisseur de modèle. Elles ont en commun les mêmes garde-fous (consentement, traitement hors du Maroc, clés chiffrées).

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Membre d'agence | `ADMIN`, `MANAGER`, `AGENT`, `ACCOUNTANT` | Connecte son Claude ou son ChatGPT ; voit et retire ses accès |
| Administrateur d'agence | `ADMIN` | Active la connexion MCP pour l'agence ; choisit le fournisseur d'IA de l'agence et sa clé |
| Équipe plateforme | `SUPER_ADMIN`, `MODERATOR` | Connecte son propre Claude à la console ; règle le fournisseur par défaut |
| Assistant externe | Client OAuth public (Claude, ChatGPT, Claude Code) | Appelle le serveur MCP avec un jeton |
| Fournisseur de modèle | Anthropic, OpenAI, Cerebras, service compatible OpenAI | Fournit le modèle qui répond à Atlas IA |

## 3. Périmètre

**Inclus :**
- serveur MCP d'agence, en lecture d'abord, puis en actions internes ;
- serveur MCP de la plateforme, en consultation seule ;
- fournisseur d'IA par agence (clé propre) ou par défaut de la plateforme, pour les fonctions de texte et de photo ;
- écrans : *Paramètres → MCP et IA* (agence) et `/plateforme/mcp` (plateforme).

**Exclu :**
- envoi de messages aux clients depuis un assistant externe (WhatsApp, e-mail, SMS) : pas en première version, même si l'assistant demande l'accord ;
- changement de statut d'un dossier depuis un assistant externe : idem ;
- écriture par la plateforme dans les données d'une agence (l'accès de support de SF-26 reste la seule voie) ;
- enregistrement dynamique des clients (RFC 7591) : l'identifiant client est saisi à la main dans l'assistant ;
- fournisseur de modèle choisi par le client final : jamais.

## 4. Exigences

### 4.1 Connexion MCP d'agence

| ID | Exigence | État |
|---|---|---|
| EX-MCP-001 | Un membre d'agence peut connecter Claude ou ChatGPT à Atlas, en suivant des étapes écrites dans l'écran *MCP et IA*. Il s'authentifie par OAuth ; aucune clé n'est copiée. | Fait |
| EX-MCP-002 | Les outils proposés à l'assistant sont ceux que le membre peut utiliser à l'écran, dans les portées qu'il a accordées (SF-28 EX-OAU-007). | Fait |
| EX-MCP-003 | Une requête sans jeton reçoit 401 avec la métadonnée de ressource protégée (RFC 9728) qui indique le serveur d'autorisation. | Fait |
| EX-MCP-004 | Le membre voit et retire ses accès MCP depuis *Paramètres → MCP et IA → Mes accès*. L'administrateur voit ceux de l'agence. Retirer reste possible en lecture seule. | Fait |
| EX-MCP-005 | L'administrateur peut couper la connexion MCP pour toute l'agence. Les jetons en cours sont alors refusés. | Fait |

**Lecture (première version)** : dossiers, annonces, rendez-vous, agenda, chiffres de l'agence, relances. Les outils sont ceux de `AssistantTools` : un changement d'outil se fait à un seul endroit.

**Actions internes (deuxième version)** : créer une tâche, créer un rendez-vous, ajouter une note à un dossier, créer un lead. Chaque outil d'écriture est annoté comme tel, pour que l'assistant demande l'accord avant de l'exécuter. L'écriture est signée « nom du membre via « Claude » » (SF-28 EX-OAU-013).

| ID | Exigence | État |
|---|---|---|
| EX-MCP-006 | Une agence en lecture seule faute d'abonnement refuse les écritures. L'assistant reçoit la raison dans la réponse de l'outil, pas une erreur 402 qu'il prendrait pour une panne (D-MCP-10). | Fait |
| EX-MCP-012 | Un manager ou un administrateur liste l'équipe (`equipe` : identifiant, nom, rôle, sans coordonnées) et confie un dossier (`attribuer_dossier`), avec le même historique et la même notification qu'à l'écran. Un membre absent de l'équipe est refusé, même si l'annuaire ne répond pas. | Fait |
| EX-MCP-007 | Les réponses ne contiennent ni téléphone ni e-mail de client, comme pour l'assistant à l'écran. | Fait |

### 4.2 Connexion MCP de la plateforme

| ID | Exigence | État |
|---|---|---|
| EX-MCP-008 | `SUPER_ADMIN` et `MODERATOR` peuvent connecter leur Claude à la console plateforme. Le rôle est relu dans chaque jeton ; il ne donne aucune agence. | Fait |
| EX-MCP-009 | Outils de consultation : à traiter, agences, vérifications, annonces signalées, journal plateforme. Aucun outil n'agit sur une donnée métier d'agence. | Fait |
| EX-MCP-010 | Chaque appel est écrit au journal plateforme, avec le nom de l'outil et la personne, jamais le contenu des données lues. | Fait |
| EX-MCP-011 | Le `MODERATOR` garde les mêmes limites qu'à l'écran (SF-26). | Fait |

### 4.3 Fournisseur de modèle

| ID | Exigence | État |
|---|---|---|
| EX-IAF-001 | La plateforme règle un fournisseur par défaut (Anthropic, OpenAI, Cerebras, ou service compatible OpenAI avec son adresse) et son modèle. | Fait |
| EX-IAF-002 | Un administrateur d'agence peut remplacer ce fournisseur par sa propre clé. L'agence paie alors sa consommation et n'est plus soumise au plafond mensuel de messages d'Atlas (SF-10). | Fait |
| EX-IAF-003 | Une clé n'est enregistrée qu'après un appel de test réussi. Elle est chiffrée au repos et n'est jamais renvoyée ni journalisée. | Fait |
| EX-IAF-004 | Si la clé de l'agence échoue, **Atlas ne bascule pas sur sa propre clé** : l'assistant et les clauses répondent « indisponible » ; les pitchs, descriptions et critères reprennent la version sans IA d'Atlas, signalée comme telle ; les administrateurs sont prévenus. Les données ne partent pas chez un autre fournisseur sans que l'agence l'ait choisi. | Fait |
| EX-IAF-005 | Le réglage couvre l'assistant Atlas IA, les clauses du compromis, les pitchs, la lecture des réponses, l'analyse des photos, les descriptions d'annonces, la lecture des critères de recherche et la suggestion au Tab. Les fonctions sans modèle de langage (fraude, doublons, rapprochement) ne reçoivent pas la clé. | Fait |
| EX-IAF-006 | Une adresse de fournisseur compatible OpenAI doit être en https et ne peut pas viser le réseau interne (comme `WebhookTargets`). | Fait |

## 5. Règles

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-MCP-01 | Un jeton MCP n'est valable que pour une agence, et le membre n'obtient que ses droits (SF-28 R-OAU-01, R-OAU-02). | Serveur de ressources |
| R-MCP-02 | Le serveur MCP n'accepte aucun jeton d'une application qui n'est pas de type MCP ; un jeton d'application SF-28 ne sert pas aux routes internes `/api/v1/**`. | Serveur de ressources |
| R-MCP-03 | Les clients MCP sont **publics** (PKCE S256 obligatoire, pas de secret). Aucun secret n'est donné à un membre pour son assistant. | Serveur d'autorisation |
| R-MCP-04 | La connexion MCP d'agence est refusée tant que le module n'est pas activé pour l'agence. | Serveur de ressources |
| R-MCP-05 | Le fournisseur de l'agence n'est jamais remplacé en silence par celui d'Atlas (EX-IAF-004). | Service d'IA |
| R-MCP-06 | Les clés de fournisseur sont passées au service `brain` à chaque appel, dans des en-têtes internes ; le `brain` ne les garde pas. | Service `brain` |
| R-MCP-07 | Le `brain` ne lit aucune donnée : il reçoit la conversation et les outils, comme aujourd'hui (SF-10). | Service `brain` |

## 6. Données

| Table | Rôle | Remarques |
|---|---|---|
| `oauth_app.kind` (SF-28) | Ajoute la valeur `MCP` : application publique pour un assistant | `V223__Oauth_app_kind.sql` |
| `llm_provider_config` | Fournisseur, modèle, adresse (compatible OpenAI seulement), clé chiffrée, portée (plateforme ou `org_id`) | `org_id` lu explicitement par les services (sans filtre d'agence), ligne plateforme `org_id = PLATFORM` ; inscrite dans `security/UnfilteredEntities` |
| `oauth_app` (plateforme) | Client MCP plateforme, unique | Créé par le script du realm, pas par une agence |

Pas de conservation des échanges avec l'assistant externe : Atlas ne garde que `api_usage` et le journal, comme pour l'API publique.

## 7. Rôles et droits

| Action | Membre | `ADMIN` | `MANAGER` | `SUPER_ADMIN` | `MODERATOR` |
|---|---|---|---|---|---|
| Connecter son assistant (agence) | Oui, si l'agence l'a activé | Oui | Oui | — | — |
| Activer la connexion MCP de l'agence | — | Oui | — | — | — |
| Choisir le fournisseur d'IA de l'agence et sa clé | — | Oui | Lecture | — | — |
| Connecter son assistant à la plateforme | — | — | — | Oui | Oui |
| Régler le fournisseur par défaut | — | — | — | Oui (`@PlatformAction`) | — |

## 8. API

| Méthode | Route | Accès |
|---|---|---|
| `POST` | `/api/public/mcp` | jeton MCP d'agence (lecture, puis écriture) |
| `POST` | `/api/public/mcp/platform` | jeton MCP plateforme (`SUPER_ADMIN`, `MODERATOR`) |
| `GET` | `/api/public/mcp/.well-known/oauth-protected-resource` | public (RFC 9728) |
| `GET`, `PUT`, `DELETE` (retour au défaut) | `/api/v1/integrations/llm/agency` | `ADMIN` (`MANAGER` lit) |
| `POST` | `/api/v1/integrations/llm/agency/test` | `ADMIN` |
| `GET`, `PUT` | `/api/v1/admin/llm/platform` | `SUPER_ADMIN`, `@PlatformAction` |

Côté `brain` : nouvelle route `POST /api/llm/check`, qui fait un appel de test au fournisseur choisi. Les autres routes de `brain` restent inchangées et reçoivent les clés en en-têtes internes.

## 9. Écrans

| Écran | Contenu |
|---|---|
| *Paramètres → MCP et IA* (`/pro/parametres/mcp`) | Onglet **Connexion** : activation (admin), adresse du serveur, identifiant client, étapes pour Claude et ChatGPT. Onglet **Mes accès** : ce que le membre a autorisé, « Retirer ». Onglet **Fournisseur d'IA** (admin) : fournisseur, modèle, clé, « Tester et enregistrer », « Revenir au défaut d'Atlas ». |
| `/plateforme/mcp` | Adresse du serveur plateforme, identifiant client, étapes, et réglage du fournisseur par défaut |

Les écrans suivent le design system (`ds-page-header`, `pro-page`). La clé n'est affichée qu'à la saisie, jamais après. Les libellés sont en français, comme le reste de l'écran.

## 10. Conformité et sécurité

- **Données personnelles** : une connexion MCP fait sortir des données de l'agence vers un assistant qui appartient à un éditeur (Claude, ChatGPT). L'écran de connexion et l'écran de consentement doivent le dire. Le traitement a lieu hors du Maroc : la déclaration CNDP doit couvrir ce transfert, comme pour les moteurs distants de `brain`.
- **Fournisseur d'IA** : même exigence de transfert. L'agence qui apporte sa clé accepte ce transfert dans l'écran, avant l'enregistrement.
- **Secrets** : clés de fournisseur chiffrées (Jasypt, comme les jetons d'intégration), jamais renvoyées, jamais journalisées, jamais passées dans une URL.
- **Contrôles** : PKCE S256 obligatoire, `state`, adresses de retour exactes (`https://claude.ai/api/mcp/auth_callback`, boucles locales pour Claude Code, adresse fournie pour ChatGPT).
- **Isolation** : `TenantIsolationSweepBackendE2ETest` étendu aux routes MCP ; un test par portée et par rôle.

## 11. Critères d'acceptation

| ID | Critère | Test |
|---|---|---|
| CA-MCP-001 | Étant donné un jeton d'application SF-28 (non MCP), quand il appelle `/api/v1/**`, alors la réponse est 403. | `PublicApiOAuthBackendE2ETest.anApplicationTokenNeverOpensTheInternalRoutes` |
| CA-MCP-002 | Étant donné un membre en « mes dossiers », quand l'assistant liste les dossiers, alors ceux d'un autre agent n'apparaissent pas. | `McpReadToolsBackendE2ETest` |
| CA-MCP-003 | Étant donné une agence en lecture seule, quand l'assistant crée une tâche, alors rien n'est créé et il reçoit la raison. | `McpActionsBackendE2ETest` |
| CA-MCP-004 | Étant donné un `MODERATOR`, quand il appelle un outil de consultation de la plateforme, alors chaque appel est au journal. | `PlatformMcpBackendE2ETest` |
| CA-MCP-005 | Étant donné une clé d'agence invalide, quand une fonction d'IA est demandée, alors elle ne passe pas à la clé d'Atlas (EX-IAF-004). | `test_llm_override.py`, `LlmFailureAlertBackendE2ETest` |
| CA-MCP-006 | Étant donné une clé enregistrée, quand on la relit, alors elle n'apparaît jamais dans la réponse ni dans les journaux. | `LlmProviderBackendE2ETest`, `test_llm_check.py`, parcours 33 |

## 12. Points à traiter avant de coder

- **Faille SF-28 corrigée le 2026-12-23** : un jeton d'application ouvrait `/api/v1/**` avec tous les droits du membre, hors portées (prouvé par un test : 200 au lieu de 403). `SecurityConfig` le refuse maintenant hors de `/api/public/v1/**`. Les futurs clients MCP devront suivre la même règle (R-MCP-02).
- **Essai réel** : aucune vraie clé de fournisseur n'a encore été essayée.
- **Dépendance SF-28** : levée, SF-28 est dans `master`.
- **Migrations** : `V219` à `V221` sont prises sur `master` ; les fournisseurs d’IA utilisent `V222`.
- **ChatGPT** : sa documentation (lue le 2026-12-23) accepte un identifiant client fourni à la main ; elle ne dit pas si un client sans secret convient. À essayer avec un vrai compte (tâche 1 du plan `2026-12-23-connexion-mcp.md`).
- **Protocole** : la révision MCP `2026-07-28` supprime la poignée de main `initialize` ; le serveur doit accepter les deux époques.
- **Keycloak** : la version du dépôt est 24.0.5. Les métadonnées MCP (RFC 9728, audience) doivent être vérifiées sur cette version.

## 13. Décisions

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-MCP-01 | Qui pilote quoi : Atlas comme serveur MCP, fournisseur d'IA, les deux ? | Les deux, en lots séparés | 2026-12-22 | Adel |
| D-MCP-02 | Actions du membre depuis un assistant externe | Lecture et actions internes ; pas de message au client ni de changement de statut | 2026-12-22 | Adel |
| D-MCP-03 | Accès de la plateforme | Consultation seule ; décisions dans la console | 2026-12-22 | Adel |
| D-MCP-04 | Clé de fournisseur | Défaut plateforme, remplaçable par une clé d'agence | 2026-12-22 | Adel |
| D-MCP-05 | Fonctions couvertes par le fournisseur choisi | Assistant, clauses, pitchs, lecture des réponses, photos | 2026-12-22 | Adel |
| D-MCP-06 | Serveur MCP en Java dans le backend, pas en service à part | Retenu : mêmes droits et même filtre d'agence que l'écran | 2026-12-22 | — |
| D-MCP-07 | Enregistrement dynamique des clients | Non : identifiant saisi à la main | 2026-12-22 | — |
| D-MCP-08 | Activation | Par l'administrateur, un assistant à la fois ; le couper retire aussitôt tous les accès | 2026-12-23 | Adel |
| D-MCP-09 | Comptable | Pas de connexion dans la première version | 2026-12-23 | Adel |
| D-MCP-10 | Agence en lecture seule | La raison du refus est rendue à l'assistant | 2026-12-23 | Adel |
| D-MCP-11 | Attribuer un dossier depuis un assistant | Manager et administrateur seulement ; nouvelle portée `dossiers.assign`, que chaque membre accorde en se reconnectant ; le client n'est pas prévenu | 2026-12-25 | Adel |

## 14. Ordre de travail

1. Fournisseurs d'IA (§ 4.3) : indépendant de SF-28.
2. Connexion MCP d'agence, lecture (§ 4.1, EX-MCP-001 à 005) : après fusion de SF-28.
3. Actions internes (EX-MCP-006, 007 et outils d'écriture).
4. Connexion MCP plateforme (§ 4.2).
5. Écrans finaux et parcours Playwright.

Chaque étape est testée avant la suivante.

## Lien avec SF-27 (2026-12-28)

- Enregistrer une clé ne suffit plus : l'administrateur allume l'IA dans l'onglet *IA de l'agence*.
- Un champ coupé dans cet onglet disparaît aussi des outils donnés à Claude et ChatGPT. Les noms y restent lisibles.
- Mistral, à son adresse européenne, s'ajoute aux fournisseurs. La plateforme a deux réglages : le fournisseur standard et celui des agences qui ont choisi l'Europe.
