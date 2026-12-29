-- SF-18 Import des contacts Google et Outlook : contacts choisis par le membre, groupes suivis,
-- téléphone et e-mail tenus à jour tant qu'ils n'ont pas été modifiés dans Atlas.

-- D'où vient un contact créé par cet import : GOOGLE_CONTACTS ou MICROSOFT_CONTACTS. Nul pour un
-- contact saisi ou importé d'un fichier.
ALTER TABLE contact ADD COLUMN source VARCHAR(30);

-- Contact Atlas suivi chez l'éditeur, pour un compte relié (EX-CTC-007, 008). Une personne
-- présente dans le carnet de deux membres a deux lignes et une seule fiche.
-- synced_phone / synced_email : dernières valeurs lues chez l'éditeur. Une fiche dont le champ
-- n'est plus égal à cette valeur a été modifiée dans Atlas : elle n'est plus mise à jour.
CREATE TABLE integration_contact_link (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    connection_id BIGINT NOT NULL,
    external_id VARCHAR(512) NOT NULL,
    contact_id BIGINT NOT NULL,
    created_contact BOOLEAN DEFAULT FALSE NOT NULL,
    synced_phone VARCHAR(50),
    synced_email VARCHAR(255),
    external_updated_at TIMESTAMP WITH TIME ZONE,
    -- Supprimé chez l'éditeur : la fiche reste et n'est plus mise à jour (EX-CTC-008).
    removed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT uk_integration_contact_link UNIQUE (connection_id, external_id),
    CONSTRAINT fk_integration_contact_link_connection FOREIGN KEY (connection_id)
        REFERENCES integration_connection (id) ON DELETE CASCADE,
    CONSTRAINT fk_integration_contact_link_contact FOREIGN KEY (org_id, contact_id)
        REFERENCES contact (org_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_integration_contact_link_contact ON integration_contact_link (org_id, contact_id);

-- Groupe (étiquette Google, dossier Outlook) importé et suivi (EX-CTC-006).
CREATE TABLE integration_contact_group (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    connection_id BIGINT NOT NULL,
    external_id VARCHAR(512) NOT NULL,
    name VARCHAR(255),
    followed_by VARCHAR(255),
    -- Dernier avis « nouveaux contacts dans un groupe suivi » : au plus un par jour.
    last_notified_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT uk_integration_contact_group UNIQUE (connection_id, external_id),
    CONSTRAINT fk_integration_contact_group_connection FOREIGN KEY (connection_id)
        REFERENCES integration_connection (id) ON DELETE CASCADE
);

-- Membres d'un groupe suivi déjà vus, par leur seul identifiant chez l'éditeur (ni nom ni
-- coordonnées : R-CTC-01). SEEN : là quand le groupe a été suivi ; PROPOSED : arrivé depuis,
-- proposé à l'import ; DISMISSED : écarté par le membre.
CREATE TABLE integration_contact_member (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    group_id BIGINT NOT NULL,
    external_id VARCHAR(512) NOT NULL,
    state VARCHAR(20) NOT NULL,
    seen_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT uk_integration_contact_member UNIQUE (group_id, external_id),
    CONSTRAINT fk_integration_contact_member_group FOREIGN KEY (group_id)
        REFERENCES integration_contact_group (id) ON DELETE CASCADE,
    CONSTRAINT ck_integration_contact_member_state CHECK (state IN ('SEEN', 'PROPOSED', 'DISMISSED'))
);
