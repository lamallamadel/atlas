package com.example.backend.branding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** SF-13, EX-MB-005 : appels à Cloudflare for SaaS, contre un faux serveur local. */
class CloudflareCustomHostnamesTest {

    private HttpServer server;
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private volatile String listAnswer = "{\"result\":[]}";
    private volatile int createStatus = 200;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/zones/zone-1/custom_hostnames",
                ex -> {
                    String body =
                            new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    calls.add(
                            ex.getRequestMethod()
                                    + " "
                                    + ex.getRequestURI()
                                    + " "
                                    + ex.getRequestHeaders().getFirst("Authorization")
                                    + " "
                                    + body);
                    String answer;
                    int status = 200;
                    switch (ex.getRequestMethod()) {
                        case "GET" -> answer = listAnswer;
                        case "POST" -> {
                            status = createStatus;
                            answer = "{\"result\":{\"id\":\"ch-123\",\"status\":\"pending\"}}";
                        }
                        default -> answer = "{\"result\":{\"id\":\"ch-123\"}}";
                    }
                    byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
                    ex.sendResponseHeaders(status, bytes.length);
                    ex.getResponseBody().write(bytes);
                    ex.close();
                });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private CloudflareCustomHostnames client(String zone, String token) {
        CloudflareCustomHostnames c = new CloudflareCustomHostnames("http://unused", zone, token);
        c.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        return c;
    }

    @Test
    void declaresTheDomainWithHttpValidationAndTheToken() {
        String id = client("zone-1", "jeton").register("immo.port.ma");

        assertThat(id).isEqualTo("ch-123");
        assertThat(calls).hasSize(2);
        assertThat(calls.get(0))
                .startsWith(
                        "GET /zones/zone-1/custom_hostnames?hostname=immo.port.ma Bearer jeton");
        assertThat(calls.get(1))
                .startsWith("POST /zones/zone-1/custom_hostnames Bearer jeton")
                .contains("\"hostname\":\"immo.port.ma\"")
                .contains("\"method\":\"http\"");
    }

    @Test
    void reusesADeclarationAlreadyMadeForTheSameName() {
        listAnswer =
                "{\"result\":[{\"id\":\"autre\",\"hostname\":\"x.port.ma\"},"
                        + "{\"id\":\"deja\",\"hostname\":\"IMMO.port.ma\"}]}";

        assertThat(client("zone-1", "jeton").register("immo.port.ma")).isEqualTo("deja");
        assertThat(calls).hasSize(1);
    }

    @Test
    void removesTheDeclarationAndRefusesWithoutSettings() {
        client("zone-1", "jeton").unregister("ch-123");
        assertThat(calls)
                .singleElement()
                .asString()
                .startsWith("DELETE /zones/zone-1/custom_hostnames/ch-123");

        client("zone-1", "jeton").unregister(null);
        assertThat(calls).hasSize(1);

        CloudflareCustomHostnames off = client("", "");
        assertThat(off.configured()).isFalse();
        assertThatThrownBy(() -> off.register("immo.port.ma"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ATLAS_CLOUDFLARE_ZONE_ID");
        assertThat(calls).hasSize(1);
    }

    @Test
    void anErrorFromCloudflareIsReported() {
        createStatus = 403;
        assertThatThrownBy(() -> client("zone-1", "jeton").register("immo.port.ma"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("403");
    }
}
