-- SF-27 (A6) : journal des appels à un modèle. Le nom des champs envoyés, jamais leur contenu.
CREATE TABLE ai_call_log (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255),
    function_code VARCHAR(32) NOT NULL,
    provider VARCHAR(32) NOT NULL,
    model VARCHAR(120),
    tokens_in BIGINT NOT NULL,
    tokens_out BIGINT NOT NULL,
    duration_ms BIGINT NOT NULL,
    calls INTEGER NOT NULL,
    succeeded BOOLEAN NOT NULL,
    fields VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_ai_call_log_created ON ai_call_log (created_at);
CREATE INDEX idx_ai_call_log_org ON ai_call_log (org_id, created_at);

-- SF-27 (A15) : Mistral, adresse européenne. La ligne 'PLATFORM-EU' est celle de la région Europe.
ALTER TABLE llm_provider_config ADD CONSTRAINT ck_llm_provider_config_provider
    CHECK (provider IN ('ANTHROPIC', 'OPENAI', 'OPENAI_COMPATIBLE', 'CEREBRAS', 'MISTRAL'));
