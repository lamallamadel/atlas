-- SF-26, lot 3 : signalements traités par l'équipe Atlas.

-- Annonce suspendue par Atlas = date remplie. Colonnes à part : le meta est modifiable par l'agence.
ALTER TABLE annonce ADD COLUMN platform_held_at TIMESTAMP;
ALTER TABLE annonce ADD COLUMN platform_hold_message VARCHAR(500);

ALTER TABLE annonce_report ADD COLUMN closed_by_platform BOOLEAN DEFAULT FALSE NOT NULL;
CREATE INDEX idx_annonce_report_status_created ON annonce_report (status, created_at);
