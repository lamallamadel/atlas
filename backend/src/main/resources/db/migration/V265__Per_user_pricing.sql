-- Grille par utilisateur (décision du 2026-12-29, SF-08) : quatre niveaux (Essentiel, Agence,
-- Premium, Réseau), un prix par utilisateur et par mois, sans utilisateurs inclus ni plafond par
-- niveau. Le nombre d'utilisateurs payés est dans « seats » ; « extra_users » n'est plus écrit.
ALTER TABLE agency_subscription ADD COLUMN seats INT NOT NULL DEFAULT 0;
ALTER TABLE agency_invoice ADD COLUMN seats INT NOT NULL DEFAULT 0;

-- Agences qui avaient déjà une offre : elles gardent le même nombre d'utilisateurs qu'avant
-- (utilisateurs inclus de l'ancien palier + utilisateurs en plus), au nouveau prix par utilisateur
-- à leur prochaine période. Les factures déjà émises gardent leurs lignes (lines_json).
UPDATE agency_subscription SET seats = extra_users + CASE plan
    WHEN 'ESSENTIEL' THEN 3 WHEN 'AGENCE' THEN 10 WHEN 'RESEAU' THEN 30 ELSE 0 END
WHERE plan IS NOT NULL;
UPDATE agency_invoice SET seats = extra_users + CASE plan
    WHEN 'ESSENTIEL' THEN 3 WHEN 'AGENCE' THEN 10 WHEN 'RESEAU' THEN 30 ELSE 0 END;

-- Prix fondateur réservé aux 20 premières agences (décision du 2026-12-29) : une seule ligne,
-- lue sous verrou à chaque place donnée. Les agences qui l'ont déjà comptent.
CREATE TABLE founder_offer (
    id INT PRIMARY KEY,
    granted INT NOT NULL
);
INSERT INTO founder_offer (id, granted)
SELECT 1, COUNT(*) FROM agency_subscription WHERE founder_until IS NOT NULL;

-- Niveau d'IA de chaque appel (rapide ou avancée), pour compter les demandes avancées du mois.
ALTER TABLE ai_call_log ADD COLUMN tier VARCHAR(16);
