-- Visites réservées en ligne (phase 4) : une ligne par réservation faite depuis la fiche annonce
-- du portail, avec le lien personnel qui permet au visiteur de la consulter ou de l'annuler.
CREATE TABLE visit_booking (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    annonce_id BIGINT NOT NULL,
    dossier_id BIGINT NOT NULL,
    appointment_id BIGINT NOT NULL,
    agent_id VARCHAR(255) NOT NULL,
    token VARCHAR(64) NOT NULL,
    phone VARCHAR(32),
    start_time TIMESTAMP NOT NULL,
    end_time TIMESTAMP NOT NULL,
    status VARCHAR(16) NOT NULL,
    lang VARCHAR(8),
    confirmation_issue VARCHAR(32),
    cancelled_at TIMESTAMP,
    -- « agent|début » tant que la visite tient : deux réservations simultanées du même créneau
    -- se heurtent à la contrainte d'unicité ; remis à NULL à l'annulation.
    slot_key VARCHAR(320),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_visit_booking_token UNIQUE (token),
    CONSTRAINT uk_visit_booking_slot UNIQUE (slot_key)
);

CREATE INDEX idx_visit_booking_phone ON visit_booking (phone, status, start_time);
CREATE INDEX idx_visit_booking_dossier ON visit_booking (dossier_id);
