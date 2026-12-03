package com.example.backend.integrations;

import java.util.List;
import java.util.Map;
import org.jasypt.encryption.StringEncryptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Chiffre au démarrage les secrets WhatsApp encore enregistrés en clair (avant le lot 3 bis, les
 * colonnes *_encrypted ne l'étaient pas). Idempotent : une valeur que la clé Jasypt sait déchiffrer
 * est laissée telle quelle.
 */
@Component
public class WhatsAppSecretsEncryption implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppSecretsEncryption.class);
    static final List<String> COLUMNS =
            List.of("api_key_encrypted", "api_secret_encrypted", "webhook_secret_encrypted");

    private final JdbcTemplate jdbc;
    private final StringEncryptor encryptor;

    public WhatsAppSecretsEncryption(
            JdbcTemplate jdbc, @Qualifier("jasyptStringEncryptor") StringEncryptor encryptor) {
        this.jdbc = jdbc;
        this.encryptor = encryptor;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int count = encryptPlaintext();
            if (count > 0) {
                log.info("Secrets WhatsApp chiffrés au démarrage : {} valeur(s)", count);
            }
        } catch (Exception e) {
            // Table absente (profil sans migrations) ou base injoignable : rien à faire ici.
            log.warn(
                    "Chiffrement des secrets WhatsApp non effectué : {}",
                    e.getClass().getSimpleName());
        }
    }

    int encryptPlaintext() {
        int count = 0;
        List<Map<String, Object>> rows =
                jdbc.queryForList(
                        "SELECT id, api_key_encrypted, api_secret_encrypted, webhook_secret_encrypted"
                                + " FROM whatsapp_provider_config");
        for (Map<String, Object> row : rows) {
            for (String column : COLUMNS) {
                Object value = row.get(column);
                if (value instanceof String raw && !raw.isEmpty() && !decryptable(raw)) {
                    jdbc.update(
                            "UPDATE whatsapp_provider_config SET " + column + " = ? WHERE id = ?",
                            encryptor.encrypt(raw),
                            row.get("id"));
                    count++;
                }
            }
        }
        return count;
    }

    private boolean decryptable(String value) {
        try {
            encryptor.decrypt(value);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
