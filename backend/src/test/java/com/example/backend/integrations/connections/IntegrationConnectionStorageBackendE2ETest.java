package com.example.backend.integrations.connections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** Stockage des connexions du socle (SF-15, lot 1.1) : jetons chiffrés, compte relié une fois. */
@BackendE2ETest
class IntegrationConnectionStorageBackendE2ETest extends BaseBackendE2ETest {

    private static final String ACCESS = "ya29.jeton-acces-en-clair";
    private static final String REFRESH = "1//jeton-renouvellement-en-clair";

    @Autowired private IntegrationConnectionRepository connections;
    @Autowired private JdbcTemplate jdbc;

    private IntegrationConnection connected(String orgId, String userId, String account) {
        IntegrationConnection c =
                IntegrationConnection.forUser(
                        orgId,
                        userId,
                        IntegrationProvider.GOOGLE,
                        IntegrationProduct.CALENDAR,
                        account);
        c.storeTokens(ACCESS, REFRESH, LocalDateTime.now().plusHours(1));
        c.moveTo(ConnectionStatus.CONNECTEE, LocalDateTime.now());
        return c;
    }

    @Test
    void tokensAreEncryptedAtRestAndReadBackInClear() {
        Long id =
                connections
                        .saveAndFlush(connected("ORG-001", "u-chiffre", "a@exemple.ma"))
                        .getId();

        Map<String, Object> raw =
                jdbc.queryForMap(
                        "SELECT access_token_encrypted, refresh_token_encrypted, status FROM"
                                + " integration_connection WHERE id = ?",
                        id);
        assertThat((String) raw.get("access_token_encrypted"))
                .isNotBlank()
                .doesNotContain("jeton-acces");
        assertThat((String) raw.get("refresh_token_encrypted"))
                .isNotBlank()
                .doesNotContain("jeton-renouvellement");
        assertThat(raw.get("status")).isEqualTo("CONNECTEE");

        IntegrationConnection read = connections.findById(id).orElseThrow();
        assertThat(read.getAccessToken()).isEqualTo(ACCESS);
        assertThat(read.getRefreshToken()).isEqualTo(REFRESH);
    }

    @Test
    void anAccountIsLinkedOncePerAgencyAndProduct() {
        connections.saveAndFlush(connected("ORG-001", "u-1", "partage@exemple.ma"));

        // Le même compte dans une autre agence, ou pour un autre produit, reste possible.
        connections.saveAndFlush(connected("ORG-002", "u-9", "partage@exemple.ma"));
        IntegrationConnection mail =
                IntegrationConnection.forUser(
                        "ORG-001",
                        "u-1",
                        IntegrationProvider.GOOGLE,
                        IntegrationProduct.MAIL,
                        "partage@exemple.ma");
        connections.saveAndFlush(mail);

        // R-INT-03 : un second membre de la même agence ne peut pas relier ce compte.
        assertThatThrownBy(
                        () ->
                                connections.saveAndFlush(
                                        connected("ORG-001", "u-2", "partage@exemple.ma")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
