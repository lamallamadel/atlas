-- SF-33, lot 5.1 (EX-AGT-060, 061, 069, 072) : plan de suivi proposé par l'agent IA « Suivi des
-- leads » quand un client ne répond plus. Rien ne part tant qu'un membre n'a pas validé le plan
-- entier : une étape d'un plan non validé n'a donc jamais de message sortant.
CREATE TABLE follow_up_plan (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    dossier_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    -- Langue du client, celle des modèles de chaque étape.
    language VARCHAR(8) NOT NULL,
    -- Dernier signe de vie du dossier quand le plan a été proposé.
    silent_since TIMESTAMP WITH TIME ZONE NOT NULL,
    validated_by VARCHAR(255),
    validated_at TIMESTAMP WITH TIME ZONE,
    -- Pourquoi le plan s'est arrêté ou a été écarté, et par qui quand c'est un membre.
    stop_reason VARCHAR(32),
    stopped_by VARCHAR(255),
    stopped_by_name VARCHAR(255),
    stopped_at TIMESTAMP WITH TIME ZONE,
    -- Un seul plan ouvert (proposé, actif ou en pause) par dossier ; vidé dès qu'il ne l'est plus.
    open_key VARCHAR(120),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_follow_up_plan_open UNIQUE (open_key),
    CONSTRAINT uk_follow_up_plan_org_id UNIQUE (org_id, id),
    CONSTRAINT ck_follow_up_plan_status CHECK (
        status IN ('PROPOSED', 'ACTIVE', 'PAUSED', 'STOPPED', 'DONE', 'DISMISSED')),
    CONSTRAINT ck_follow_up_plan_language CHECK (language IN ('fr', 'ar')),
    CONSTRAINT fk_follow_up_plan_dossier FOREIGN KEY (org_id, dossier_id)
        REFERENCES dossier (org_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_follow_up_plan_dossier ON follow_up_plan (org_id, dossier_id, status);
CREATE INDEX idx_follow_up_plan_status ON follow_up_plan (org_id, status, created_at);

CREATE TABLE follow_up_step (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    plan_id BIGINT NOT NULL,
    position INTEGER NOT NULL,
    -- J+n : jours après la validation du plan.
    delay_days INTEGER NOT NULL,
    -- Échéance, posée à la validation ; vide tant que le plan est proposé.
    due_at TIMESTAMP WITH TIME ZONE,
    channel VARCHAR(16) NOT NULL,
    category VARCHAR(16) NOT NULL,
    template_name VARCHAR(255) NOT NULL,
    text TEXT NOT NULL,
    status VARCHAR(16) NOT NULL,
    outbound_message_id BIGINT,
    -- Reports dus à la limite de WhatsApp (erreur 131049).
    postponed INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_follow_up_step_position UNIQUE (plan_id, position),
    CONSTRAINT ck_follow_up_step_position CHECK (position BETWEEN 1 AND 4),
    CONSTRAINT ck_follow_up_step_delay CHECK (delay_days BETWEEN 1 AND 60),
    CONSTRAINT ck_follow_up_step_channel CHECK (channel IN ('WHATSAPP', 'EMAIL', 'SMS')),
    CONSTRAINT ck_follow_up_step_category CHECK (category IN ('FOLLOW_UP', 'OTHER_LISTINGS')),
    CONSTRAINT ck_follow_up_step_status CHECK (
        status IN ('PLANNED', 'SENT', 'POSTPONED', 'SKIPPED', 'FAILED')),
    CONSTRAINT ck_follow_up_step_postponed CHECK (postponed BETWEEN 0 AND 2),
    CONSTRAINT fk_follow_up_step_plan FOREIGN KEY (org_id, plan_id)
        REFERENCES follow_up_plan (org_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_follow_up_step_due ON follow_up_step (status, due_at);
