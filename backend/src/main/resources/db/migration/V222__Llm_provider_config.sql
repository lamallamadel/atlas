-- SF-29 (fournisseurs d'IA, lot 5) : fournisseur du modèle qui sert Atlas IA.
-- Une ligne par agence (org_id = identifiant de l'agence) et une ligne plateforme
-- (org_id = 'PLATFORM'). Pas de ligne = fournisseur des variables du serveur.
-- La clé est chiffrée (EncryptedStringConverter), jamais renvoyée.
CREATE TABLE llm_provider_config (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    provider VARCHAR(32) NOT NULL,
    model VARCHAR(120) NOT NULL,
    base_url VARCHAR(500),
    api_key_encrypted TEXT NOT NULL,
    verified_at TIMESTAMP NOT NULL,
    alerted_at TIMESTAMP,
    transfer_accepted_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_llm_provider_config_org UNIQUE (org_id)
);
