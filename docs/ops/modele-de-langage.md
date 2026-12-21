# Modèle de langage (Claude Haiku)

- Statut : branché le 2026-12-21, **coupé par défaut**
- Choix : Claude Haiku 5.5 (Anthropic), décidé le 2026-12-21

## Ce qu'il fait marcher

| Fonction | Sans modèle | Avec Claude |
| --- | --- | --- |
| Lecture des photos (pièce, équipements, état, incohérences) | erreur 503, rien n'est lu | analyse de chaque photo importée |
| Description de l'annonce | texte fixe tiré de la fiche | description rédigée à partir des faits |
| Clauses particulières du compromis | bouton masqué | clauses proposées, « [à préciser] » si flou |
| Critères lus dans les messages | règles (budget en darija ou en arabe manqué) | règles + modèle, chaque critère garde sa citation |
| Message de proposition WhatsApp / SMS | texte fixe | texte rédigé, rejeté si un chiffre n'est pas dans la fiche |
| Lecture des réponses du client | règles | règles, modèle en secours |

L'assistant conversationnel (`brain/agent`) n'est pas branché sur Claude.

Le code est dans `brain/claude_client.py`, appelé par `vision/providers.py`, `document/clauses.py`,
`match/extract.py` et `match/pitch.py`. Les garde-fous existants ne changent pas : le backend vérifie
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

Si OpenAI est aussi allumé, il passe en premier ; Claude passe avant Ollama.

## Coût estimé

Prix publics du 2026-12-21 : 0,10 $ par million de tokens en entrée, 0,50 $ en sortie (prompts de
moins de 100 000 tokens). Pour 50 agences (environ 20 000 photos, 10 000 messages et 250 compromis
par mois, hypothèses), de l'ordre de 10 à 20 $ par mois. Estimation à vérifier sur la console après
un mois d'usage.
