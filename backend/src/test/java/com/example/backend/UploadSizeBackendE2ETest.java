package com.example.backend;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Taille des envois, par le vrai serveur web (MockMvc ne passe pas par Tomcat et ne voit pas ses
 * limites). L'application accepte 10 Mo par photo ou document : Spring ne doit pas couper avant, et
 * un fichier trop gros reçoit une réponse 413 lisible, pas une erreur 500.
 */
@BackendE2ETest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class UploadSizeBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "UPLOAD-SIZE-A";

    @LocalServerPort private int port;
    @Autowired private JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();

    @AfterEach
    void deleteTheTestAgency() {
        List<String> tables =
                jdbc.queryForList(
                        "SELECT LOWER(table_name) FROM information_schema.columns WHERE"
                                + " LOWER(column_name) = 'org_id' AND LOWER(table_schema) = 'public'",
                        String.class);
        for (int pass = 0; pass < 4; pass++) {
            for (String table : tables) {
                try {
                    jdbc.update("DELETE FROM " + table + " WHERE org_id = ?", ORG);
                } catch (DataAccessException stillReferenced) {
                    // une autre passe
                }
            }
        }
    }

    private static String token() {
        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        String payload =
                "{\"sub\":\"upload-admin\",\"roles\":[\"ADMIN\"],\"org_id\":\"" + ORG + "\"}";
        return "mock-demo-"
                + enc.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8))
                + "."
                + enc.encodeToString(payload.getBytes(StandardCharsets.UTF_8))
                + ".demo";
    }

    private String csrf;

    /** Jeton CSRF, lu comme le navigateur dans le cookie XSRF-TOKEN d'une première lecture. */
    private String csrf() throws Exception {
        if (csrf == null) {
            HttpResponse<String> r =
                    http.send(
                            HttpRequest.newBuilder(
                                            URI.create("http://localhost:" + port + "/api/v1/me"))
                                    .header("Authorization", "Bearer " + token())
                                    .header("X-Org-Id", ORG)
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
            csrf =
                    r.headers().allValues("Set-Cookie").stream()
                            .filter(c -> c.startsWith("XSRF-TOKEN="))
                            .map(c -> c.substring("XSRF-TOKEN=".length()).split(";")[0])
                            .findFirst()
                            .orElse("");
        }
        return csrf;
    }

    private HttpRequest.Builder request(String path) throws Exception {
        String token = csrf();
        HttpRequest.Builder b =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Authorization", "Bearer " + token())
                        .header("X-Org-Id", ORG);
        if (!token.isEmpty()) {
            b.header("X-XSRF-TOKEN", token).header("Cookie", "XSRF-TOKEN=" + token);
        }
        return b;
    }

    private long newListing() throws Exception {
        String body =
                "{\"title\":\"Taille des photos\",\"type\":\"SALE\",\"city\":\"Tanger\",\"price\":1,"
                        + "\"currency\":\"MAD\",\"surface\":50,\"description\":\"Annonce de test\"}";
        HttpResponse<String> r =
                http.send(
                        request("/api/v1/annonces")
                                .header("Content-Type", "application/json")
                                .POST(HttpRequest.BodyPublishers.ofString(body))
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).as(r.body()).isLessThan(300);
        return objectMapper.readTree(r.body()).get("id").asLong();
    }

    private static byte[] jpeg(int size) {
        byte[] b = new byte[size];
        new java.util.Random(7).nextBytes(b);
        b[0] = (byte) 0xFF;
        b[1] = (byte) 0xD8;
        b[2] = (byte) 0xFF;
        b[3] = (byte) 0xE0;
        b[size - 2] = (byte) 0xFF;
        b[size - 1] = (byte) 0xD9;
        return b;
    }

    private HttpResponse<String> upload(long listing, byte[] file) throws Exception {
        String boundary = "----atlas" + System.nanoTime();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(
                ("--"
                                + boundary
                                + "\r\nContent-Disposition: form-data; name=\"files\";"
                                + " filename=\"salon.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n")
                        .getBytes(StandardCharsets.UTF_8));
        out.write(file);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return http.send(
                request("/api/v1/annonces/" + listing + "/media")
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void aThreeMegabytePhotoIsAccepted() throws Exception {
        HttpResponse<String> r = upload(newListing(), jpeg(3 * 1024 * 1024));
        assertThat(r.statusCode()).as(r.body()).isLessThan(300);
    }

    @Test
    void aFileAboveTheLimitGetsA413InFrench_notA500() throws Exception {
        HttpResponse<String> r = upload(newListing(), jpeg(11 * 1024 * 1024));
        assertThat(r.statusCode()).as(r.body()).isEqualTo(413);
        assertThat(r.body()).contains("FILE_TOO_LARGE").contains("10 Mo");
    }
}
