-- Changement de logiciel comptable : l'ancien reste, avec ses factures et ses références, en
-- lecture seule. Une ligne par logiciel ; active_org_id (vide une fois remplacé) garde un seul
-- logiciel actif par agence, sans index partiel (absent de H2).
ALTER TABLE accounting_connection ADD COLUMN replaced_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE accounting_connection ADD COLUMN active_org_id VARCHAR(255);
UPDATE accounting_connection SET active_org_id = org_id;
ALTER TABLE accounting_connection DROP CONSTRAINT uk_accounting_connection_org;
ALTER TABLE accounting_connection ADD CONSTRAINT uk_accounting_connection_active UNIQUE (active_org_id);
ALTER TABLE accounting_connection ADD CONSTRAINT ck_accounting_connection_active CHECK (
    (replaced_at IS NULL AND active_org_id IS NOT NULL AND active_org_id = org_id)
    OR (replaced_at IS NOT NULL AND active_org_id IS NULL));
CREATE INDEX idx_accounting_connection_org ON accounting_connection (org_id);
