# SF-29 Connexion MCP et fournisseurs d'IA : piloter Atlas depuis Claude ou ChatGPT, choisir le modèle qui sert Atlas IA

> **Type** : TO-BE (prolonge SF-10 et SF-28)  
> **Statut** : Brouillon, rien n'est codé. Rédigé le 2026-12-22 à la demande d'Adel.  
> **Source de vérité** : Oui (serveur MCP d'Atlas, fournisseurs de modèles de langage par agence et par plateforme)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-22, sur `master` au commit `7017d385`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-28_applications_tierces_oauth.md` (applications OAuth, autorisations, retrait) : **pas encore dans `master`**, lots 4.1 et 4.2 sur `feat/oauth-applications`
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
| Fournisseur de modèle | Anthropic, OpenAI, service compatible OpenAI | Fournit le modèle qui répond à Atlas IA |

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
| EX-MCP-001 | Un membre d'agence peut connecter Claude ou ChatGPT à Atlas, en suivant des étapes écrites dans l'écran *MCP et IA*. Il s'authentifie par OAuth ; aucune clé n'est copiée. | À faire |
| EX-MCP-002 | Les outils proposés à l'assistant sont ceux que le membre peut utiliser à l'écran, dans les portées qu'il a accordées (SF-28 EX-OAU-007). | À faire |
| EX-MCP-003 | Une requête sans jeton reçoit 401 avec la métadonnée de ressource protégée (RFC 9728) qui indique le serveur d'autorisation. | À faire |
| EX-MCP-004 | Le membre voit et retire ses accès MCP depuis *Paramètres → Compte → Applications autorisées* (SF-28 EX-OAU-017). L'administrateur voit ceux de l'agence. | À faire, dépend de SF-28 |
| EX-MCP-005 | L'administrateur peut couper la connexion MCP pour toute l'agence. Les jetons en cours sont alors refusés. | À faire |

**Lecture (première version)** : dossiers, annonces, rendez-vous, agenda, chiffres de l'agence, relances. Les outils sont ceux de `AssistantTools` : un changement d'outil se fait à un seul endroit.

**Actions internes (deuxième version)** : créer une tâche, créer un rendez-vous, ajouter une note à un dossier, créer un lead. Chaque outil d'écriture est annoté comme tel, pour que l'assistant demande l'accord avant de l'exécuter. L'écriture est signée « nom du membre via « Claude » » (SF-28 EX-OAU-013).

| ID | Exigence | État |
|---|---|---|
| EX-MCP-006 | Une agence en lecture seule faute d'abonnement refuse les écritures (402), comme pour les clés (SF-28 R-OAU-07). | À faire |
| EX-MCP-007 | Les réponses ne contiennent ni téléphone ni e-mail de client, comme pour l'assistant à l'écran. | À faire |

### 4.2 Connexion MCP de la plateforme

| ID | Exigence | État |
|---|---|---|
| EX-MCP-008 | `SUPER_ADMIN` et `MODERATOR` peuvent connecter leur Claude à la console plateforme. Le rôle est relu dans chaque jeton ; il ne donne aucune agence. | À faire |
| EX-MCP-009 | Outils de consultation : à traiter, agences, vérifications, annonces signalées, journal plateforme. Aucun outil n'agit sur une donnée métier d'agence. | À faire |
| EX-MCP-010 | Chaque appel est écrit au journal plateforme, avec le nom de l'outil et la personne, jamais le contenu des données lues. | À faire |
| EX-MCP-011 | Le `MODERATOR` garde les mêmes limites qu'à l'écran (SF-26). | À faire |

### 4.3 Fournisseur de modèle

| ID | Exigence | État |
|---|---|---|
| EX-IAF-001 | La plateforme règle un fournisseur par défaut (Anthropic, OpenAI, ou service compatible OpenAI avec son adresse) et son modèle. | À faire |
| EX-IAF-002 | Un administrateur d'agence peut remplacer ce fournisseur par sa propre clé. L'agence paie alors sa consommation et n'est plus soumise au plafond mensuel de messages d'Atlas (SF-10). | À faire |
| EX-IAF-003 | Une clé n'est enregistrée qu'après un appel de test réussi. Elle est chiffrée au repos et n'est jamais renvoyée ni journalisée. | À faire |
| EX-IAF-004 | Si la clé de l'agence échoue, **Atlas ne bascule pas sur sa propre clé** : la fonction répond indisponible et les administrateurs sont prévenus. Les données ne partent pas chez un autre fournisseur sans que l'agence l'ait choisi. | À faire |
| EX-IAF-005 | Le réglage couvre l'assistant Atlas IA, les clauses du compromis, les pitchs, la lecture des réponses et l'analyse des photos. Les autres fonctions restent sur le réglage du serveur. | À faire |
| EX-IAF-006 | Une adresse de fournisseur compatible OpenAI doit être en https et ne peut pas viser le réseau interne (comme `WebhookTargets`). | À faire |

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
| `oauth_app.kind` (SF-28) | Ajoute la valeur `MCP` : application publique pour un assistant | Migration **à numéroter à la fusion** (V219 est prise sur `feat/oauth-applications`) |
| `llm_provider_config` | Fournisseur, modèle, adresse (compatible OpenAI seulement), clé chiffrée, portée (plateforme ou `org_id`) | `org_id` filtré, ligne plateforme sans agence ; à inscrire dans `security/UnfilteredEntities` |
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
| `GET`, `PUT` | `/api/v1/integrations/llm/agency` | `ADMIN` (`MANAGER` lit) |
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
| CA-MCP-001 | Étant donné un jeton d'application SF-28 (non MCP), quand il appelle `/api/v1/**`, alors la réponse est 403. | À écrire (faille à corriger, voir § 12) |
| CA-MCP-002 | Étant donné un membre en « mes dossiers », quand l'assistant liste les dossiers, alors ceux d'un autre agent n'apparaissent pas. | À écrire |
| CA-MCP-003 | Étant donné une agence en lecture seule, quand l'assistant crée une tâche, alors la réponse est 402. | À écrire (après le lot 2) |
| CA-MCP-004 | Étant donné un `MODERATOR`, quand il appelle un outil de consultation de la plateforme, alors chaque appel est au journal. | À écrire |
| CA-MCP-005 | Étant donné une clé d'agence invalide, quand une fonction d'IA est demandée, alors elle répond indisponible et ne passe pas à la clé d'Atlas. | À écrire |
| CA-MCP-006 | Étant donné une clé enregistrée, quand on la relit, alors elle n'apparaît jamais dans la réponse ni dans les journaux. | À écrire |

## 12. Points à traiter avant de coder

- **Faille à corriger sur `feat/oauth-applications`** (pas encore dans `master`) : un jeton d'application SF-28 est accepté sur `/api/v1/**` avec tous les droits du membre, hors portées. À confirmer par un test qui échoue, puis à corriger avant la fusion de SF-28. Cette faille ne concerne pas `master` aujourd'hui.
- **Dépendance SF-28** : les lots de connexion MCP attendent la fusion de SF-28 dans `master`. Les fournisseurs d'IA (§ 4.3) ne dépendent pas de SF-28 et peuvent avancer avant.
- **Migrations** : `V219` est prise par `feat/oauth-applications` ; les numéros seront revérifiés à la fusion.
- **Chatgpt** : la documentation d'OpenAI ne dit pas si son ajout de serveur MCP accepte un identifiant client saisi à la main. À vérifier avec un vrai compte avant de figer EX-MCP-001 ; sinon, il faudra l'enregistrement automatique (DCR ou CIMD), à décider à part.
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

## 14. Ordre de travail

1. Fournisseurs d'IA (§ 4.3) : indépendant de SF-28.
2. Connexion MCP d'agence, lecture (§ 4.1, EX-MCP-001 à 005) : après fusion de SF-28.
3. Actions internes (EX-MCP-006, 007 et outils d'écriture).
4. Connexion MCP plateforme (§ 4.2).
5. Écrans finaux et parcours Playwright.

Chaque étape est testée avant la suivante.
