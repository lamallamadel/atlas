-- Le passage automatique de « Nouveau » à « En qualification » devient un choix de l'administrateur.
-- Coupé pour toutes les agences, y compris celles qui l'avaient sans le savoir.
ALTER TABLE lead_scoring_config ADD COLUMN auto_qualification_enabled BOOLEAN NOT NULL DEFAULT FALSE;
