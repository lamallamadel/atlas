# Modèle de langage (Claude Haiku, Cerebras en développement)

- Statut : branché le 2026-12-21, **coupé par défaut**
- Choix : Claude Haiku 5.5 (Anthropic), décidé le 2026-12-21

## Accord de l'agence d'abord (SF-27)

Un fournisseur réglé ne suffit pas : rien ne part tant que l'administrateur de l'agence n'a pas allumé
l'IA (*Paramètres → MCP et IA → IA de l'agence*). Le backend pose alors `X-LLM-Allowed` ; sans cet
en-tête, le brain n'appelle aucun moteur, clés du serveur comprises (sauf `/api/llm/check`).

| Variable du backend | Rôle |
| --- | --- |
| `ATLAS_AI_ANNEX_VERSION` | Version du texte de l'annexe IA. Vide : aucune agence ne peut allumer l'IA |

Le fournisseur en Europe (Mistral, `https://api.eu.mistral.ai`) se règle à l'écran, dans
`/plateforme/mcp`. La même page montre les appels par agence et par fonction. Cerebras réglé sur le
serveur est refusé en production.

## Ce qu'il fait marcher

| Fonction | Sans modèle | Avec Claude |
| --- | --- | --- |
| Lecture des photos (pièce, équipements, état, incohérences) | erreur 503, rien n'est lu | analyse de chaque photo importée |
| Description de l'annonce | texte fixe tiré de la fiche | description rédigée à partir des faits |
| Clauses particulières du compromis | bouton masqué | clauses proposées, « [à préciser] » si flou |
| Critères lus dans les messages | règles (budget en darija ou en arabe manqué) | règles + modèle, chaque critère garde sa citation |
| Message de proposition WhatsApp / SMS | texte fixe | texte rédigé, rejeté si un chiffre n'est pas dans la fiche |
| Lecture des réponses du client | règles | règles, modèle en secours |
| Atlas IA (`brain/assistant`) : questions, cartes d'action | erreur 503, rien n'est gardé | réponses avec les outils d'Atlas |
| Atlas IA : pièces jointes (PDF, photos) | refusées (422) | lues pour la question, jamais gardées ; sans Claude, OpenAI lit les photos seulement |
| Atlas IA : suggestion au Tab en mode « Par Claude » | suggestion sans IA | suite proposée par le modèle |

L'ancien agent (`brain/agent`) n'est pas branché sur Claude. Les pièces jointes d'Atlas IA partent à
Anthropic avec la question (même transfert que le reste, voir CNDP ci-dessous).

Le choix du moteur, les délais et le repli sont dans `brain/llm/gateway.py`, seule entrée de toutes les
fonctions ; les clients sont `claude.py`, `cerebras.py` et `mistral.py`. Les garde-fous existants ne changent pas : le backend vérifie
les chiffres des clauses et des messages, et chaque critère doit citer le texte du client.

## Avant de l'allumer en production

1. **CNDP** : Anthropic traite les données aux États-Unis. Le transfert demande une autorisation de
   la CNDP (formulaire F118, jusqu'à deux mois), une fois la société marocaine créée. Ajouter
   Anthropic à la liste des sous-traitants (pages légales, page Sécurité et données) et au contrat
   avec les agences. Ne pas allumer en production avant l'autorisation.
2. **Compte et clé** : créer un compte sur la console Claude (platform.claude.com), acheter des
   crédits, créer une clé API. La clé ne va jamais dans le dépôt.
3. **Serveur** : dans `infra/.env` du serveur, poser `ANTHROPIC_API_KEY=…` et
   `ANTHROPIC_ENABLED=true`, puis `docker compose up -d brain`. `GET /health` du brain doit
   afficher `"anthropic": true`.

En préprod (démonstration), on peut l'allumer pour tester avec des données fictives seulement.

## Réglages

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `ANTHROPIC_ENABLED` | `false` | Allume le moteur (il faut aussi la clé) |
| `ANTHROPIC_API_KEY` | vide | Clé API, posée sur le serveur seulement |
| `ANTHROPIC_MODEL` | `claude-haiku-5-5` | Modèle des textes |
| `ANTHROPIC_VISION_MODEL` | vide (= `ANTHROPIC_MODEL`) | Modèle des photos, si l'on veut un modèle plus fort pour elles |
| `ANTHROPIC_EFFORT` | `low` | Profondeur de réflexion (`low`, `medium`, `high`) |

Si plusieurs moteurs sont allumés, l'ordre est : OpenAI, Claude, Cerebras, Ollama. Le suivant prend
le relais quand l'un échoue.

## Coût estimé

Prix publics du 2026-12-21 : 0,10 $ par million de tokens en entrée, 0,50 $ en sortie (prompts de
moins de 100 000 tokens). Pour 50 agences (environ 20 000 photos, 10 000 messages et 250 compromis
par mois, hypothèses), de l'ordre de 10 à 20 $ par mois. Estimation à vérifier sur la console après
un mois d'usage.

## Cerebras choisi à l'écran (SF-29)

Cerebras est un choix de *Paramètres → MCP et IA → Fournisseur d'IA* (agence) et de `/plateforme/mcp`
(défaut de la plateforme) : une clé et un modèle, sans adresse. Le brain passe par `llm/cerebras.py`,
qui adapte les schémas et envoie les photos en entier ; ne pas utiliser « Service compatible OpenAI »
pour Cerebras. Les variables `CEREBRAS_*` ci-dessous ne comptent alors pas, sauf l'adresse et le nombre
d'essais. Atlas IA lit les photos jointes si le modèle le peut, jamais les PDF. Avec `gpt-oss-120b`,
les photos ne sont pas analysées. Les données partent chez une société américaine : l'agence l'accepte
à l'enregistrement ; pour le défaut de la plateforme, c'est à Atlas d'en répondre (CNDP).

## Cerebras, moteur du serveur pour le développement

Compte Cerebras de développement (21 décembre 2026), API compatible OpenAI (`https://api.cerebras.ai/v1`),
appelée par `brain/llm/cerebras.py` avec le SDK `openai` déjà
présent. **Données fictives seulement** : Cerebras est une société américaine et ne publie pas où
ses serveurs traitent les requêtes ni combien de temps il les garde.

| Modèle | Images | Sortie JSON stricte | Quota du compte |
| --- | --- | --- | --- |
| `qwen-3.8-27b` | oui | oui | 450 requêtes/min, 648 000/jour |
| `gpt-oss-120b` | non | oui | 5 requêtes/min, 2 400/jour |
| `inkling-2-small` | oui (aperçu limité) | non documenté | 15 requêtes/min, 900/jour |

`qwen-3.8-27b` sert par défaut aux textes et aux photos. Les images partent en base64 (Cerebras
refuse les adresses https), 10 Mio par requête au plus. Quand le quota de la minute est atteint
(429), le client réessaie trois fois avec une attente croissante.

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `CEREBRAS_ENABLED` | `false` | Allume le moteur (il faut aussi la clé) |
| `CEREBRAS_API_KEY` | vide | Clé API, posée sur la machine seulement |
| `CEREBRAS_MODEL` | `qwen-3.8-27b` | Critères, messages, descriptions |
| `CEREBRAS_VISION_MODEL` | vide (= `CEREBRAS_MODEL`) | Photos : `qwen-3.8-27b` ou `inkling-2-small` |
| `CEREBRAS_CLAUSES_MODEL` | vide (= `CEREBRAS_MODEL`) | Clauses : `gpt-oss-120b` possible |
| `CEREBRAS_REASONING_EFFORT` | vide (défaut du modèle) | `none`, `low`, `medium`, `high` selon le modèle |

Pour l'essayer en local ou en préprod avec des données de démonstration : `CEREBRAS_ENABLED=true`
et `CEREBRAS_API_KEY=…` dans `infra/.env`, puis `docker compose up -d brain`.
