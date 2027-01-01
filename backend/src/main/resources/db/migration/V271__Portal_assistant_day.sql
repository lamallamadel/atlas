-- Assistant du portail (SF-33, EX-AGT-040, lot 2) : compteur du jour, par organisation.
-- Une ligne par organisation et par jour (jour du Maroc) : fenêtres ouvertes et visiteurs
-- transmis. L'organisation de la plateforme porte le portail commun (mode ATLAS) ; une agence
-- porte son domaine propre, et les visiteurs qui lui sont transmis d'où qu'ils viennent.
-- Aucune donnée personnelle : ni adresse IP, ni identifiant de visiteur, ni texte.
-- La colonne du jour s'appelle on_day : DAY est un mot réservé de H2.
CREATE TABLE portal_assistant_day (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    on_day DATE NOT NULL,
    conversations INTEGER DEFAULT 0 NOT NULL,
    handoffs INTEGER DEFAULT 0 NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT uk_portal_assistant_day_org_day UNIQUE (org_id, on_day)
);
