-- Statistiques d'utilisation de l'API : appels refusés par la limite de la clé (429), comptés à part.
ALTER TABLE api_usage ADD COLUMN rate_limited_count BIGINT DEFAULT 0;
