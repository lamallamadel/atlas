# Brain — Atlasia AI Services (Unified Monolith)

## Architecture

Le brain est un **monolithe FastAPI unifié** qui regroupe tous les services AI sous un seul process et un seul port.

### Structure
```
brain/
├── main.py              # Point d'entrée FastAPI — inclut tous les routers
├── config.py            # Configuration unique (variables d'environnement / .env)
├── security.py          # Vérification X-API-Key partagée par tous les routers
├── conftest.py          # Config pytest (fournit API_KEY de test)
├── tests/               # Tests transverses (sécurité, nego)
├── Dockerfile           # Image unique pour le monolith
├── requirements.txt     # Dépendances globales
├── assistant/           # Assistant Atlas IA : un tour du modèle avec appels d'outils (le serveur Atlas exécute les outils)
│   ├── turn.py
│   └── router.py
├── document/            # Extraction et analyse de documents
│   └── router.py
├── vision/              # Lecture des photos (pièce, équipements, matériaux, mobilier, état, époque, surfaces estimées) + profil et description
├── dupli/               # Détection de doublons (embeddings sentence-transformers + cosinus)
│   └── router.py
├── fraud/               # Détection de fraude
│   └── router.py
├── match/               # Matching annonces/dossiers
│   └── router.py
├── nego/                # Aide à la négociation
│   └── router.py
├── proposal/            # Génération de propositions
│   └── router.py
├── scoring/             # Scoring de leads (prix/m², étage, surface, etc.)
│   └── router.py
└── training/            # Données et scripts d'entraînement
```

### Port unique
- **Port 8000** — Tous les endpoints sont exposés sur ce port unique
- Health check : `GET /health`

### Configuration
Toute la configuration est dans `config.py` (classe `Settings`), lue depuis les variables d'environnement
ou un fichier `.env` dans le dossier courant :

| Variable | Défaut | Rôle |
|---|---|---|
| `API_KEY` | **obligatoire** | Clé attendue dans le header `X-API-Key` |
| `OPENAI_ENABLED` / `OPENAI_API_KEY` / `OPENAI_MODEL` | `false` / vide / `gpt-4o-mini` | LLM distant (assistant, clauses) |
| `OLLAMA_ENABLED` / `OLLAMA_URL` / `OLLAMA_MODEL` | `false` / `http://ollama:11434` / `mistral:7b` | LLM local (clauses) |
| `SEUIL_DOUBLON` | `0.85` | Seuil de similarité pour les doublons |
| `OPENAI_VISION_MODEL` | vide (= `OPENAI_MODEL`) | Modèle de vision OpenAI |
| `ANTHROPIC_ENABLED` / `ANTHROPIC_API_KEY` / `ANTHROPIC_MODEL` | `false` / vide / `claude-haiku-5-5` | Claude (photos, clauses, critères, messages) ; traitement aux États-Unis, voir `docs/ops/modele-de-langage.md` |
| `ANTHROPIC_VISION_MODEL` / `ANTHROPIC_EFFORT` | vide (= `ANTHROPIC_MODEL`) / `low` | Modèle des photos ; profondeur de réflexion |
| `CEREBRAS_ENABLED` / `CEREBRAS_API_KEY` / `CEREBRAS_MODEL` | `false` / vide / `qwen-3.8-27b` | Cerebras, développement seulement (données fictives) |
| `CEREBRAS_VISION_MODEL` / `CEREBRAS_CLAUSES_MODEL` / `CEREBRAS_REASONING_EFFORT` | vides (= `CEREBRAS_MODEL`, défaut du modèle) | Modèle des photos, des clauses ; réflexion |
| `OLLAMA_VISION_MODEL` | `llava:7b` | Modèle de vision local (Ollama) |
| `VISION_TIMEOUT_SECONDS` | `60` | Délai max d'un appel de vision |

Tests : `cd brain && python -m pytest`

### Docker
```yaml
# docker-compose.yml (production) ou docker-compose.local.yml
brain:
  build:
    context: ../brain
    dockerfile: Dockerfile
  ports:
    - "8000:8000"
  environment:
    API_KEY: ${BRAIN_API_KEY:-change-me-in-production}
```

### Intégration Spring Boot
- Le backend Spring Boot contacte le brain via des URLs unifiées :
  - `BRAIN_SCORING_URL=http://brain:8000`
  - `BRAIN_DUPLI_URL=http://brain:8000`
  - `BRAIN_FRAUD_URL=http://brain:8000`
  - `BRAIN_MATCH_URL=http://brain:8000`
  - `BRAIN_PROPOSAL_URL=http://brain:8000`
  - `BRAIN_NEGO_URL=http://brain:8000`
  - `BRAIN_ASSISTANT_URL=http://brain:8000`
  - `BRAIN_DOCUMENT_URL=http://brain:8000`
- WebClient avec header `X-API-Key`
- Retry x2, timeout 5s
- Fallback si service down

### Endpoints par module
| Module | Endpoint pattern | Description |
|--------|-----------------|-------------|
| Scoring | `/api/scoring/*` | Score 0-100 basé sur prix/m², étage, surface |
| Dupli | `/api/dupli/*` | Détection doublons (embeddings multilingues, cosinus, seuil `SEUIL_DOUBLON` = 0.85) |
| Fraud | `/api/fraud/*` | Détection de fraude |
| Match | `/api/match/*` | Matching annonces/dossiers |
| Proposal | `/api/proposal/*` | Génération d'emails et propositions |
| Nego | `/api/nego/*` | Aide à la négociation |
| Assistant | `/api/assistant/turn`, `/api/assistant/capabilities` | Un tour de l'assistant Atlas IA : Claude, puis OpenAI, puis Cerebras (développement) ; 503 `LLM_UNAVAILABLE` sans moteur |
| Document | `/api/document/*` | Extraction et analyse de documents |

## Prochaines étapes (Evolution)
- Affiner la consigne de l'assistant (`assistant/turn.py`) avec le jeu de questions d'essai
- Entraîner des modèles spécifiques pour le matching (au lieu du random actuel)
- Intégrer un vrai LLM pour la génération de propositions (emails)