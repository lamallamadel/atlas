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
 * Chiffre au démarrage les secrets encore enregistrés en clair : WhatsApp, e-mail, SMS et webhooks
 * sortants. Idempotent : une valeur que la clé Jasypt sait déchiffrer est laissée telle quelle.
 */
@Component
public class SecretsEncryption implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SecretsEncryption.class);
    static final Map<String, List<String>> COLUMNS =
            Map.of(
                    "whatsapp_provider_config",
                    List.of(
                            "api_key_encrypted",
                            "api_secret_encrypted",
                            "webhook_secret_encrypted"),
                    "email_provider_config",
                    List.of(
                            "smtp_password_encrypted",
                            "api_key_encrypted",
                            "webhook_secret_encrypted"),
                    "sms_provider_config",
                    List.of(
                            "twilio_auth_token_encrypted",
                            "aws_access_key_encrypted",
                            "aws_secret_key_encrypted",
                            "webhook_secret_encrypted"),
                    "webhook_subscription",
                    List.of("secret"));

    private final JdbcTemplate jdbc;
    private final StringEncryptor encryptor;

    public SecretsEncryption(
            JdbcTemplate jdbc, @Qualifier("jasyptStringEncryptor") StringEncryptor encryptor) {
        this.jdbc = jdbc;
        this.encryptor = encryptor;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int count = encryptPlaintext();
            if (count > 0) {
                log.info("Secrets chiffrés au démarrage : {} valeur(s)", count);
            }
        } catch (Exception e) {
            // Table absente (profil sans migrations) ou base injoignable : rien à faire ici.
            log.warn("Chiffrement des secrets non effectué : {}", e.getClass().getSimpleName());
        }
    }

    int encryptPlaintext() {
        int count = 0;
        for (Map.Entry<String, List<String>> table : COLUMNS.entrySet()) {
            count += encryptPlaintext(table.getKey(), table.getValue());
        }
        return count;
    }

    private int encryptPlaintext(String table, List<String> columns) {
        int count = 0;
        for (Map<String, Object> row :
                jdbc.queryForList("SELECT id, " + String.join(", ", columns) + " FROM " + table)) {
            for (String column : columns) {
                Object value = row.get(column);
                if (value instanceof String raw && !raw.isEmpty() && !decryptable(raw)) {
                    jdbc.update(
                            "UPDATE " + table + " SET " + column + " = ? WHERE id = ?",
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
