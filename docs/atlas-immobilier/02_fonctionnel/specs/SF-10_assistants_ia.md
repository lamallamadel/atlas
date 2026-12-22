# SF-10 Assistants IA : l'IA propose, l'agent décide

> **Type** : AS-IS  
> **Statut** : Validé (décrit le code). **Visible au lancement** (décision produit du 2026-12-14).  
> **Source de vérité** : Oui (fonctions IA visibles par l'agence et leurs garde-fous)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `7a93ba0`  
> **Dépendances** :  
- `docs/adr/0009-brain-et-ml-service-en-python.md` (services brain et ml-service)  
- `docs/adr/0006-donnees-apprentissage-issue-des-dossiers.md` (score de conversion)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-09_messagerie_whatsapp.md` (envoi des pitchs)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (modules `next_actions`, `conversion_score`, `closing`)

## 1. En bref

Les fonctions IA d'Atlas aident l'agent sans agir à sa place. Chacune produit une proposition (texte, score, suggestion) que l'agent lit, corrige et valide avant que quoi que ce soit parte chez un client ou modifie une annonce. Les calculs passent par le service `brain` (FastAPI) et, pour le score de conversion, par `ml-service`. Côté modèle de langage, OpenAI est coupé par défaut ; Ollama (local) est possible.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent | `PRO` | Lit les propositions, corrige, valide ou rejette |
| Manager, administrateur | `MANAGER`, `ADMIN` | Règlent le mode des modules (observation ou actif) |
| Client final | aucun | Reçoit seulement ce que l'agent a validé |

## 3. Fonctions et exigences

| ID | Fonction | Ce que fait l'IA | Ce que décide l'agent | État |
|---|---|---|---|---|
| EX-IA-001 | Pitch d'un bien à un acheteur | Rédige un brouillon à partir de l'annonce et du profil | Corrige et envoie (WhatsApp ou SMS) | Livré |
| EX-IA-002 | Lecture des réponses au pitch | Lit l'intention du client et les créneaux proposés | Accepte la visite ou relance | Livré |
| EX-IA-003 | Acheteurs pour un bien (appariement inversé) | Classe les dossiers acheteurs compatibles avec une annonce | Choisit à qui proposer, écarte | Livré |
| EX-IA-004 | Biens pour un dossier | Score de compatibilité dossier ↔ biens, y compris hors marché | Propose ou non au client | Livré |
| EX-IA-005 | Analyse des photos | Décrit les photos, propose une description | Applique la description ou non | Livré |
| EX-IA-006 | Doublons d'annonces | Signale les annonces proches (seuil 0,85) | Fusionne, garde ou ignore | Livré |
| EX-IA-007 | Fraude sur une annonce | Donne un indice de risque | Modère | Livré |
| EX-IA-008 | Clauses du compromis | Met en forme les clauses ; les montants sont recalculés et vérifiés par le code | Relit et produit le document | Livré (module `closing`) |
| EX-IA-009 | Prochaines actions | Règles toutes les 15 min, suggestions par dossier | Suit ou donne son avis | Livré, en observation par défaut |
| EX-IA-010 | Score de conversion | Probabilité qu'un dossier aboutisse (ml-service, avec contrôle de qualité du modèle) | Priorise | Livré, en observation par défaut |
| EX-IA-011 | Assistant conversationnel | Répond aux questions de l'agent sur ses données | Agit lui-même | Étape 1 livrée : lecture seule, conversations gardées (`/api/v1/assistant`, voir `03_technique/20_assistant_atlas_ia.md`) |
| EX-IA-012 | Score des prospects | Prédiction et tests A/B du modèle | Priorise | Livré, test A/B en échec en CI (table manquante) |

## 4. Règles

| ID | Règle |
|---|---|
| R-IA-01 | Aucune proposition de l'IA ne part chez un client ni ne modifie une annonce sans action explicite de l'agent. |
| R-IA-02 | Un montant ou une date dans un document n'est jamais pris tel que l'IA l'a écrit : le code le recalcule et le vérifie. |
| R-IA-03 | Un module en observation calcule et journalise, mais n'affiche rien qui pousse l'agent à agir ; le passage en mode actif est un choix de l'agence. |
| R-IA-04 | Le score de conversion n'est servi que si le modèle passe le contrôle de qualité d'ml-service (ADR 0006). |
| R-IA-05 | Les données envoyées à un modèle de langage externe restent coupées par défaut (OpenAI désactivé). |

## 5. API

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

## 6. Questions ouvertes

Les évolutions décidées le 2026-12-21 (preuves, liste blanche des champs, journal des appels, assistant branché, fusion d'`ml-service`, modèle d'absences) sont dans `SF-27_amelioration_ia.md` ; ses décisions D2 à D4 répondent aux deux premières questions ci-dessous.

- Quand passer `next_actions` et `conversion_score` du mode observation au mode actif : à l'ouverture, ou après quelques mois de données ?
- Faut-il un modèle de langage hébergé (OpenAI ou autre) au lancement, avec quelles données envoyées et quel accord des agences ?
- Quelles fonctions IA sont incluses dans chaque palier (SF-08) ?
