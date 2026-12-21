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

    # Analyse visuelle des photos (module vision)
    openai_vision_model: str = ""  # vide = openai_model (gpt-4o-mini sait lire les images)
    ollama_vision_model: str = "llava:7b"
    vision_timeout_seconds: float = 60.0
    vision_max_image_bytes: int = 10 * 1024 * 1024

    # Détection de doublons (similarité cosinus des embeddings)
    seuil_doublon: float = 0.85
    dupli_model_name: str = "paraphrase-multilingual-MiniLM-L12-v2"


settings = Settings()
