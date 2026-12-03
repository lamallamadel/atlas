-- Paramètres, lot 2 : profil professionnel des membres d'agence (téléphone, présentation, photo)
-- et coordonnées de l'agence (adresse, téléphone, e-mail, site, logo). Nom, prénom et e-mail de
-- connexion restent dans Keycloak.
CREATE TABLE user_profile (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    phone VARCHAR(32),
    bio VARCHAR(600),
    photo_path VARCHAR(500),
    photo_content_type VARCHAR(64),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uk_user_profile_org_user UNIQUE (org_id, user_id)
);

ALTER TABLE organization ADD COLUMN address_line VARCHAR(255);
ALTER TABLE organization ADD COLUMN city VARCHAR(120);
ALTER TABLE organization ADD COLUMN contact_phone VARCHAR(32);
ALTER TABLE organization ADD COLUMN contact_email VARCHAR(255);
ALTER TABLE organization ADD COLUMN website VARCHAR(255);
ALTER TABLE organization ADD COLUMN logo_path VARCHAR(500);
ALTER TABLE organization ADD COLUMN logo_content_type VARCHAR(64);
