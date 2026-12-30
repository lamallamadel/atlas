"""Configuration unique du brain.

Tous les modules lisent leurs réglages ici. Les valeurs viennent des variables
d'environnement (Docker Compose) ou d'un fichier `.env` dans le dossier courant.
"""

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    # Sécurité : obligatoire, le service refuse de démarrer sans API_KEY.
    api_key: str
    allowed_origins: list[str] = ["http://localhost:8080", "http://localhost:4200"]

    # « development » permet le moteur Cerebras du serveur (données fictives). Toute autre valeur le refuse.
    brain_env: str = "production"

    # Mistral, adresse européenne (UE ou AELE). La clé vient de l'agence ou de la plateforme, jamais d'ici.
    mistral_base_url: str = "https://api.eu.mistral.ai/v1"

    # LLM local (Ollama)
    ollama_enabled: bool = False
    ollama_url: str = "http://ollama:11434"
    ollama_model: str = "mistral:7b"

    # LLM distant (OpenAI)
    openai_enabled: bool = False
    openai_api_key: str = ""
    openai_model: str = "gpt-4o-mini"

    # LLM distant (Claude, Anthropic). Coupé par défaut.
    # Le traitement a lieu hors du Maroc (États-Unis) : ne l'allumer qu'une fois le transfert
    # autorisé par la CNDP. La clé vient de l'environnement du serveur, jamais du dépôt.
    anthropic_enabled: bool = False
    anthropic_api_key: str = ""
    anthropic_model: str = "claude-haiku-5-5"
    anthropic_vision_model: str = ""  # vide = anthropic_model (Claude Haiku 5.5 lit les images)
    # Profondeur de réflexion du modèle : low, medium, high. "low" suffit pour extraire et mettre en forme.
    anthropic_effort: str = "low"
    # IA avancée des niveaux Premium et Réseau (grille du 2026-12-29), demandée par le serveur Atlas
    # (en-tête X-LLM-Tier) ; vide = IA rapide pour tous.
    anthropic_advanced_model: str = "claude-sonnet-5-6"
    anthropic_deep_effort: str = "high"  # Réseau : réflexion plus poussée

    # LLM distant de développement (Cerebras, API compatible OpenAI). Coupé par défaut.
    # Données fictives seulement : Cerebras ne publie pas où il traite les requêtes.
    cerebras_enabled: bool = False
    cerebras_api_key: str = ""
    cerebras_base_url: str = "https://api.cerebras.ai/v1"
    cerebras_model: str = "qwen-3.8-27b"  # textes (critères, messages, descriptions)
    cerebras_vision_model: str = ""  # vide = cerebras_model ; qwen-3.8-27b et inkling-2-small lisent les images
    cerebras_clauses_model: str = ""  # vide = cerebras_model ; gpt-oss-120b possible (5 requêtes/minute)
    # Réflexion du modèle : vide = défaut du modèle ; none, low, medium, high selon le modèle.
    cerebras_reasoning_effort: str = ""
    cerebras_max_retries: int = 3  # nouvel essai, avec attente, si le quota de la minute est atteint

    # Analyse visuelle des photos (module vision)
    openai_vision_model: str = ""  # vide = openai_model (gpt-4o-mini sait lire les images)
    ollama_vision_model: str = "llava:7b"
    vision_timeout_seconds: float = 60.0
    vision_max_image_bytes: int = 10 * 1024 * 1024

    # Détection de doublons (similarité cosinus des embeddings)
    seuil_doublon: float = 0.85
    dupli_model_name: str = "paraphrase-multilingual-MiniLM-L12-v2"


settings = Settings()
