package com.example.backend;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.dto.PongResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class SmokeTests {

    @LocalServerPort private int port;

    @Autowired private TestRestTemplate restTemplate;

    @Test
    void healthEndpointReturnsUp() {
        String url = "http://localhost:" + port + "/actuator/health";
        ResponseEntity<Map> response = restTemplate.getForEntity(url, Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("status")).isEqualTo("UP");
    }

    @Test
    void pingEndpointReturns200WithPong() {
        String url = "http://localhost:" + port + "/api/v1/ping";

        // All /api/* endpoints require tenant header
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Org-Id", "org123");
        headers.add("X-Correlation-Id", "test-correlation-id");

        // Security is enabled: a mock token that carries the agency of the X-Org-Id header.
        // In tests/local runs, the JwtDecoder falls back to a permissive decoder
        // when issuer-uri is not configured (or set to "mock" in application-test.yml).
        headers.setBearerAuth("mock-token-org123");

        ResponseEntity<PongResponse> response =
                restTemplate.exchange(
                        url,
                        org.springframework.http.HttpMethod.GET,
                        new HttpEntity<>(headers),
                        PongResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("pong");
    }
}
