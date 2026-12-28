# SF-10 Assistants IA : l'IA propose, l'agent décide

> **Type** : AS-IS  
> **Statut** : Validé (décrit le code). **Visible au lancement** (décision produit du 2026-12-14).  
> **Source de vérité** : Oui (fonctions IA visibles par l'agence et leurs garde-fous)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-28, sur `master` au commit `25829fe`, plus la branche `feat/sf10-ia` (photos par lien)  
> **Dépendances** :  
- `docs/adr/0009-brain-et-ml-service-en-python.md` (services brain et ml-service)  
- `docs/adr/0006-donnees-apprentissage-issue-des-dossiers.md` (score de conversion)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-09_messagerie_whatsapp.md` (envoi des pitchs)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (modules `next_actions`, `conversion_score`, `closing`)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-29_mcp_et_fournisseurs_ia.md` (fournisseur de modèle choisi par l'agence)

## 1. En bref

Les fonctions IA d'Atlas aident l'agent sans agir à sa place. Chacune produit une proposition (texte, score, suggestion) que l'agent lit, corrige et valide avant que quoi que ce soit parte chez un client ou modifie une annonce. Les calculs passent par le service `brain` (FastAPI) ; le score de conversion y est aussi, dans `brain/conversion/`. Toute l'IA générative est coupée tant que l'administrateur de l'agence n'a pas accepté l'annexe IA (SF-27).

Côté modèle de langage, quatre moteurs sont câblés dans le `brain` : Cerebras, Claude (Anthropic), OpenAI et Ollama. Tous sont coupés dans les valeurs par défaut du dépôt (`brain/config.py`, `infra/docker-compose.*.yml`) ; la mise en marche se fait dans l'environnement du serveur. Le moteur utilisé en développement est **Cerebras** (`CEREBRAS_ENABLED=true`, `CEREBRAS_API_KEY`, modèle `qwen-3.8-27b` par défaut). Une agence peut aussi choisir son propre fournisseur et sa clé (SF-29) : seul ce moteur sert alors, sans repli. La section 4 dit ce qui marche avec Cerebras allumé.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent | `PRO` | Lit les propositions, corrige, valide ou rejette |
| Manager, administrateur | `MANAGER`, `ADMIN` | Règlent le mode des modules (observation ou actif) |
| Client final | aucun | Reçoit seulement ce que l'agent a validé |

## 3. Fonctions et exigences

| ID | Fonction | Ce que fait l'IA | Ce que décide l'agent | État |
|---|---|---|---|---|
| EX-IA-001 | Pitch d'un bien à un acheteur | Rédige un brouillon à partir de l'annonce et du profil | Corrige et envoie (WhatsApp ou SMS) | Livré. Avec un modèle allumé, texte rédigé par le modèle puis contrôlé (longueur, liens, chiffres absents de la fiche) ; sinon, modèle de message fixe |
| EX-IA-002 | Lecture des réponses au pitch | Lit l'intention du client et les créneaux proposés | Accepte la visite ou relance | Livré. Règles d'abord ; avec un modèle allumé, l'intention du modèle n'est gardée que si sa citation figure dans le message |
| EX-IA-013 | Critères de recherche d'un dossier | Lit les messages du client et en tire les critères (budget en darija et en arabe compris) ; chaque critère doit s'appuyer sur une citation du message | Corrige les critères | Livré. Avec un modèle allumé, extraction par le modèle ; sinon, règles (français, darija, arabe) |
| EX-IA-003 | Acheteurs pour un bien (appariement inversé) | Classe les dossiers acheteurs compatibles avec une annonce | Choisit à qui proposer, écarte | Livré |
| EX-IA-004 | Biens pour un dossier | Score de compatibilité dossier ↔ biens, y compris hors marché | Propose ou non au client | Livré |
| EX-IA-005 | Analyse des photos | Décrit les photos, propose une description | Applique la description ou non | Livré, photos téléversées et photos importées par lien. Une photo par lien est téléchargée par le serveur Atlas (https seulement, jamais le réseau interne, 10 Mo au plus) puis envoyée comme image : tous les moteurs la lisent. Si elle ne se télécharge pas, le lien part tel quel (OpenAI et Claude seuls le lisent) |
| EX-IA-006 | Doublons d'annonces | Signale les annonces proches (seuil 0,85) | Fusionne, garde ou ignore | Livré |
| EX-IA-007 | Fraude sur une annonce | Donne un indice de risque | Modère | Livré |
| EX-IA-008 | Clauses du compromis | Met en forme les clauses ; les montants sont recalculés et vérifiés par le code | Relit et produit le document | Livré (module `closing`). Avec Cerebras, modèle `CEREBRAS_CLAUSES_MODEL` s'il est posé, sinon `CEREBRAS_MODEL` |
| EX-IA-009 | Prochaines actions | Règles toutes les 15 min, suggestions par dossier | Suit ou donne son avis | Livré, en observation par défaut |
| EX-IA-010 | Score de conversion | Probabilité qu'un dossier aboutisse (`brain/conversion/`, avec contrôle de qualité du modèle) | Priorise | Code livré, en observation par défaut. Aucun modèle entraîné : il faut des dossiers clos par agence (ADR 0006). Ne dépend pas de Cerebras |
| EX-IA-011 | Assistant conversationnel | Répond aux questions de l'agent sur ses données, propose des actions, suggère la suite d'une saisie | Valide chaque action proposée, agit lui-même | Livré : questions, actions proposées à valider (étape 2), tâches programmées, compétences (`/api/v1/assistant`, voir `03_technique/20_assistant_atlas_ia.md`). Avec le Cerebras du serveur, pièces jointes refusées |
| EX-IA-012 | Score des prospects | Prédiction et tests A/B du modèle | Priorise | Partie à règles livrée ; prédiction apprise sans modèle entraîné. Ne dépend pas de Cerebras |

## 4. Avec Cerebras allumé

État lu dans le code le 2026-12-27 (`bc5396f`), sans appel réel. Réglages : `CEREBRAS_ENABLED=true`, `CEREBRAS_API_KEY` dans l'environnement ; `CEREBRAS_MODEL` (défaut `qwen-3.8-27b`, lit les images), `CEREBRAS_VISION_MODEL` et `CEREBRAS_CLAUSES_MODEL` facultatifs (vides = `CEREBRAS_MODEL`). Quand plusieurs moteurs sont allumés, l'ordre est OpenAI, Claude, Cerebras, Ollama (assistant : Claude, OpenAI, Cerebras).

| Fonction | Avec Cerebras | Remarque |
|---|---|---|
| Pitch et relance (EX-IA-001) | Marche | Contrôle du texte avant affichage ; repli sur le message fixe |
| Lecture des réponses (EX-IA-002) | Marche | Citation exigée |
| Critères de recherche (EX-IA-013) | Marche | Critère gardé seulement s'il est justifié par le texte |
| Photos téléversées et description (EX-IA-005) | Marche | `CEREBRAS_VISION_MODEL` ou `CEREBRAS_MODEL` |
| Photos importées par lien (EX-IA-005) | Marche | Téléchargées par le serveur Atlas, puis envoyées comme image |
| Clauses du compromis (EX-IA-008) | Marche | `gpt-oss-120b` possible, 5 requêtes par minute |
| Assistant : questions, actions proposées, suite de saisie (EX-IA-011) | Marche | Pièces jointes refusées avec le Cerebras du serveur |
| Appariement, doublons, fraude, prochaines actions (EX-IA-003, 004, 006, 007, 009) | Marche, sans modèle de langage | Règles et embeddings locaux |
| Score de conversion (EX-IA-010) | Ne marche pas | Aucun modèle entraîné |
| Score appris des prospects (EX-IA-012) | Ne marche pas | Aucun modèle entraîné |

Le code réserve le Cerebras du serveur aux données fictives : Cerebras ne publie pas où il traite les requêtes (loi 09-08, transfert hors du Maroc). Pour des données réelles d'agences, il faut un fournisseur dont le transfert est autorisé, ou le choix de l'agence (SF-29).

## 5. Règles

| ID | Règle |
|---|---|
| R-IA-01 | Aucune proposition de l'IA ne part chez un client ni ne modifie une annonce sans action explicite de l'agent. |
| R-IA-02 | Un montant ou une date dans un document n'est jamais pris tel que l'IA l'a écrit : le code le recalcule et le vérifie. |
| R-IA-03 | Un module en observation calcule et journalise, mais n'affiche rien qui pousse l'agent à agir ; le passage en mode actif est un choix de l'agence. |
| R-IA-04 | Le score de conversion n'est servi que si le modèle passe le contrôle de qualité de `brain/conversion/` (ADR 0006). |
| R-IA-05 | Les moteurs de langage externes (Cerebras, Claude, OpenAI) restent coupés dans les valeurs par défaut du dépôt ; ils s'allument par l'environnement du serveur ou par le choix de l'agence (SF-29). Le Cerebras du serveur ne reçoit que des données fictives. |
| R-IA-06 | Une photo importée par lien n'est téléchargée que depuis une adresse https publique : le serveur refuse la boucle locale, les réseaux privés et les métadonnées du cloud, à chaque redirection (3 au plus). L'image n'est pas gardée. |

## 6. API

| Chemin | Usage |
|---|---|
| `/api/v1/annonces/{id}/buyer-matches/**` | Acheteurs compatibles, brouillon et envoi du pitch, visite, relance |
| `/api/v1/dossiers/{id}/matches`, `/{id}/match-off-market` | Biens compatibles avec un dossier |
| `/api/v1/annonces/{id}/vision`, `/vision/analyze`, `/vision/apply-description` | Analyse des photos |
| `POST /api/v1/annonces/duplicates`, `POST /api/v1/annonces/{id}/fraud` | Doublons et fraude |
| `/api/v1/dossiers/{id}/closing/**` | Clauses et document du compromis |
| `/api/v1/next-actions/**` | Prochaines actions, avis de l'agent, mode |
| `/api/v1/dossiers/{id}/conversion-score`, `/api/v1/learning/conversion-score/**` | Score de conversion, rapport, mode |
| `/api/v1/assistant/**` | Assistant Atlas IA (conversations, questions) |

Le détail des chemins est dans `03_architecture/09_reference_api.md`.

## 7. Questions ouvertes

Les évolutions décidées le 2026-12-21 (preuves, liste blanche des champs, journal des appels, assistant branché, fusion d'`ml-service`, modèle d'absences) sont dans `SF-27_amelioration_ia.md` ; ses décisions D2 à D4 répondent aux deux premières questions ci-dessous.

- Quand passer `next_actions` et `conversion_score` du mode observation au mode actif : à l'ouverture, ou après quelques mois de données ?
- Quel fournisseur pour les données réelles des agences (Cerebras reste pour le développement), avec quelles données envoyées et quel accord des agences ?
- Quelles fonctions IA sont incluses dans chaque palier (SF-08) ?
