-- SF-26, lot 1 : console de la plateforme. V200 et V201 sont pris dans migration-h2.

-- Organisation suspendue par l'équipe Atlas : colonne remplie. Annonces, programmes et mandats
-- gardent leur statut ; ils sont masqués tant que la date est là.
ALTER TABLE organization ADD COLUMN suspended_at TIMESTAMP;

-- Journal des actions de l'équipe Atlas, hors filtre d'organisation : lu par SUPER_ADMIN
-- seulement. Une ligne ne se modifie pas et ne se supprime pas.
CREATE TABLE platform_journal (
    id BIGSERIAL PRIMARY KEY,
    occurred_at TIMESTAMP NOT NULL,
    actor_id VARCHAR(255) NOT NULL,
    actor_name VARCHAR(255) NOT NULL,
    action VARCHAR(64) NOT NULL,
    org_id VARCHAR(255),
    target VARCHAR(255),
    reason VARCHAR(500)
);
CREATE INDEX ix_platform_journal_org ON platform_journal (org_id, occurred_at);
CREATE INDEX ix_platform_journal_time ON platform_journal (occurred_at);
