-- Lot 3 bis : configuration WhatsApp saisie par l'agence. Le numéro tel que Meta le confirme
-- (affichage, nom vérifié, qualité) et la date du dernier contrôle réussi. Les secrets restent
-- dans les colonnes *_encrypted, désormais chiffrées (Jasypt) par l'application.
ALTER TABLE whatsapp_provider_config ADD COLUMN display_phone_number VARCHAR(32);
ALTER TABLE whatsapp_provider_config ADD COLUMN verified_name VARCHAR(255);
ALTER TABLE whatsapp_provider_config ADD COLUMN quality_rating VARCHAR(16);
ALTER TABLE whatsapp_provider_config ADD COLUMN verified_at TIMESTAMP;
