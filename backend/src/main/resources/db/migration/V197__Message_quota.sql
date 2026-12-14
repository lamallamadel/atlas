-- Messages inclus (SF-08, quotas validés le 2026-12-14). Deux façons d'envoyer coexistent :
-- AGENCY = les comptes Meta / Twilio de l'agence, qui la facturent (hors quota, comme avant) ;
-- ATLAS = un compte d'Atlas, les messages comptent dans le quota du palier. Toutes les agences
-- existantes restent sur AGENCY.
ALTER TABLE whatsapp_provider_config ADD COLUMN billing_mode VARCHAR(16) DEFAULT 'AGENCY' NOT NULL;
ALTER TABLE sms_provider_config ADD COLUMN billing_mode VARCHAR(16) DEFAULT 'AGENCY' NOT NULL;

-- Compteur mensuel par agence (period = « 2027-03 ») : unités utilisées (1 message WhatsApp à
-- modèle = 1, 1 SMS = 10), unités des packs du mois (500 par pack), dernière alerte (80 ou 100 %).
CREATE TABLE message_quota_usage (
    id BIGSERIAL PRIMARY KEY,
    org_id VARCHAR(255) NOT NULL,
    period VARCHAR(7) NOT NULL,
    used_units INTEGER DEFAULT 0 NOT NULL,
    pack_units INTEGER DEFAULT 0 NOT NULL,
    alert_level INTEGER DEFAULT 0 NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    CONSTRAINT uk_message_quota_usage_org_period UNIQUE (org_id, period)
);
