-- Parcours Playwright 32 et 45 : agence PARC-WA dont le WhatsApp est branché (numéro factice). Les
-- secrets sont en clair ici ; WhatsAppSecretsEncryption les chiffre au démarrage. Aucun message ne
-- part vraiment : le parcours lit ce qu'Atlas IA prépare.
INSERT INTO whatsapp_provider_config (org_id, api_key_encrypted, api_secret_encrypted, webhook_secret_encrypted,
    phone_number_id, business_account_id, display_phone_number, enabled, created_at, updated_at)
VALUES ('PARC-WA', 'jeton-factice', 'secret-factice', 'verification-factice', 'pn-parcours-wa', '320032',
    '+212 5 22 00 00 32', TRUE, TIMESTAMP '2026-12-01 00:00:00', TIMESTAMP '2026-12-01 00:00:00');
