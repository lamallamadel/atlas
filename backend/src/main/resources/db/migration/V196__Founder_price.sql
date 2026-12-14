-- Prix fondateur (décision du 2026-12-14) : 50 % pendant les 12 premiers mois payés, pour toute
-- agence qui choisit son offre tant que l'offre est ouverte. Les périodes qui commencent avant
-- founder_until sont à moitié prix. Vide pour les agences existantes : rien ne change pour elles.
ALTER TABLE agency_subscription ADD COLUMN founder_until TIMESTAMP;
