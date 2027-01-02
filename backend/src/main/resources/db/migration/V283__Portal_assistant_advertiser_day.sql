-- SF-33, lot 6, seconde demande (EX-AGT-111, EX-AGT-112 ; D-AGT-17) : mesure de neutralité de
-- l'assistant du portail commun, par annonceur et par jour (jour du Maroc).
-- cited : annonces de l'annonceur citées par les recherches de l'assistant sur le portail commun.
-- handoffs : visiteurs transmis à l'annonceur depuis le portail commun (un dossier créé).
-- refused : passages de main refusés sur le portail commun (l'agence ne reçoit pas de visiteur).
-- advertiser : l'organisation d'une agence, ou OWNERS pour tous les particuliers ensemble : aucun
-- compteur n'est tenu au nom d'un particulier.
-- Le domaine propre d'une agence n'entre pas ici : l'assistant n'y parle que de ses annonces.
-- Aucune donnée personnelle : ni visiteur, ni texte, ni critère de recherche.
-- La colonne du jour s'appelle on_day : DAY est un mot réservé de H2.
CREATE TABLE portal_assistant_advertiser_day (
    id BIGSERIAL PRIMARY KEY,
    advertiser VARCHAR(255) NOT NULL,
    on_day DATE NOT NULL,
    cited INTEGER DEFAULT 0 NOT NULL,
    handoffs INTEGER DEFAULT 0 NOT NULL,
    refused INTEGER DEFAULT 0 NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT uk_portal_assistant_advertiser_day UNIQUE (advertiser, on_day)
);
