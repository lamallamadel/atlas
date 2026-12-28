-- Créneau personnel d'un membre (réunion, congé, médecin) : sans client, titre lu par son auteur
-- seul. Une table à part, car un rendez-vous (appointment) a toujours un dossier.

CREATE TABLE agenda_block (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    title VARCHAR(120) NOT NULL,
    start_time TIMESTAMP WITH TIME ZONE NOT NULL,
    end_time TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT ck_agenda_block_dates CHECK (end_time > start_time)
);
CREATE INDEX idx_agenda_block_member ON agenda_block (org_id, user_id, start_time);
