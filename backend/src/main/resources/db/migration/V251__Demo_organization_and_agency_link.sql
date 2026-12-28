-- SF-04 Pipeline démo B2B.

-- EX-DEM-003 (décision D1) : l'organisation Bayteo, où travaille l'équipe et où arrivent les
-- demandes de démo en production (réglage ATLAS_PLATFORM_ORG_ID, BAYTEO par défaut sur le
-- serveur). Rien n'est créé si elle existe déjà ; sa clé publique est posée au démarrage.
INSERT INTO organization (org_id, org_type, display_name, verified, created_at, updated_at)
SELECT 'BAYTEO', 'PLATFORM', 'Bayteo', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM organization WHERE org_id = 'BAYTEO');

-- EX-DEM-026 (décisions D4 et D5) : une agence créée depuis une démo gagnée garde le lien vers ce
-- dossier (une seule agence par démo) et une copie du profil saisi dans la demande.
ALTER TABLE organization ADD COLUMN demo_dossier_id BIGINT;
ALTER TABLE organization ADD COLUMN demo_profile ${json_type};
CREATE UNIQUE INDEX uk_organization_demo_dossier ON organization (demo_dossier_id);
