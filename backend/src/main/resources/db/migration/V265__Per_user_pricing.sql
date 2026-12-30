-- Grille par utilisateur (décision du 2026-12-29, SF-08) : quatre niveaux (Essentiel, Agence,
-- Premium, Réseau), un prix par utilisateur et par mois, sans utilisateurs inclus ni plafond par
-- niveau. Le nombre d'utilisateurs payés est dans « seats » ; « extra_users » n'est plus écrit.
ALTER TABLE agency_subscription ADD COLUMN seats INT NOT NULL DEFAULT 0;
ALTER TABLE agency_invoice ADD COLUMN seats INT NOT NULL DEFAULT 0;

-- Prix fondateur réservé aux 20 premières agences (décision du 2026-12-29) : une seule ligne,
-- lue sous verrou à chaque place donnée. L'offre n'est pas encore en ligne : aucune place prise.
CREATE TABLE founder_offer (
    id INT PRIMARY KEY,
    granted INT NOT NULL
);
INSERT INTO founder_offer (id, granted) VALUES (1, 0);

-- Niveau d'IA de chaque appel (rapide ou avancée), pour compter les demandes avancées du mois.
ALTER TABLE ai_call_log ADD COLUMN tier VARCHAR(16);
