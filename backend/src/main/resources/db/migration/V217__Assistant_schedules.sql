-- Assistant Atlas IA (étape 4) : tâches programmées d'un utilisateur (brief du matin, préparation
-- des visites, relances en retard, semaine en chiffres). Chaque envoi est noté une fois par clé
-- (« BRIEF:2026-12-22 », « VISITE:<rendez-vous> ») : jamais deux fois le même.
CREATE TABLE assistant_schedule (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    -- Nom et e-mail lus dans le jeton au moment où la personne active la tâche.
    user_name VARCHAR(255),
    user_email VARCHAR(255),
    -- BRIEF, VISITES, RELANCES, SEMAINE
    kind VARCHAR(20) NOT NULL,
    enabled BOOLEAN NOT NULL,
    email_enabled BOOLEAN NOT NULL,
    last_run_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_assistant_schedule UNIQUE (org_id, user_id, kind)
);

CREATE TABLE assistant_schedule_run (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    schedule_id BIGINT NOT NULL REFERENCES assistant_schedule (id) ON DELETE CASCADE,
    run_key VARCHAR(100) NOT NULL,
    conversation_id BIGINT REFERENCES assistant_conversation (id) ON DELETE SET NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_assistant_schedule_run UNIQUE (schedule_id, run_key)
);
