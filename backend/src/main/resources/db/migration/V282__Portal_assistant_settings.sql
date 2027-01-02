-- SF-33, lot 6, première demande (EX-AGT-110 ; T-AGT-03) : réglages de l'assistant du portail
-- commun, tenus par l'équipe Atlas depuis la console de la plateforme.
-- Une seule ligne, d'identifiant 1 : l'interrupteur du portail commun, son plafond de
-- conversations par jour et le budget d'IA du mois, en dirhams.
-- Aucune ligne tant que l'équipe Atlas n'a rien enregistré : les propriétés du serveur valent
-- alors (portail commun allumé sous le coupe-circuit atlas.portal-assistant.enabled, plafond
-- atlas.portal-assistant.daily-cap). La première écriture crée la ligne, qui les remplace.
-- monthly_budget reste vide tant que le budget n'est pas réglé (D-AGT-15) ; il ne borne rien
-- avant que l'IA du portail commun existe (lot 7).
-- changed_by et changed_by_name : le membre de l'équipe Atlas qui a fait le dernier changement.
CREATE TABLE portal_assistant_settings (
    id SMALLINT PRIMARY KEY,
    enabled BOOLEAN NOT NULL,
    daily_cap INTEGER NOT NULL,
    monthly_budget INTEGER,
    changed_by VARCHAR(255),
    changed_by_name VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT ck_portal_assistant_settings_single CHECK (id = 1),
    CONSTRAINT ck_portal_assistant_settings_cap CHECK (daily_cap >= 0),
    CONSTRAINT ck_portal_assistant_settings_budget CHECK (monthly_budget IS NULL OR monthly_budget >= 0)
);
