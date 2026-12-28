package com.example.backend.brain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RemotePhotoFetcherTest {

    private HttpServer server;
    private String base;
    private final HttpClient client =
            HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .proxy(HttpClient.Builder.NO_PROXY)
                    .build();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext(
                "/photo.jpg", exchange -> reply(exchange, 200, "image/jpeg; charset=binary", 3));
        server.createContext("/page", exchange -> reply(exchange, 200, "text/html", 3));
        server.createContext(
                "/grosse.jpg",
                exchange -> reply(exchange, 200, "image/jpeg", RemotePhotoFetcher.MAX_BYTES + 1));
        server.createContext(
                "/redirige",
                exchange -> {
                    exchange.getResponseHeaders().add("Location", "/interne/photo.jpg");
                    exchange.sendResponseHeaders(302, -1);
                    exchange.close();
                });
        server.createContext(
                "/boucle",
                exchange -> {
                    exchange.getResponseHeaders().add("Location", "/boucle");
                    exchange.sendResponseHeaders(302, -1);
                    exchange.close();
                });
        server.start();
        base = "http://localhost:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static void reply(
            com.sun.net.httpserver.HttpExchange exchange, int status, String type, int size)
            throws java.io.IOException {
        exchange.getResponseHeaders().add("Content-Type", type);
        exchange.sendResponseHeaders(status, size);
        try (OutputStream out = exchange.getResponseBody()) {
            byte[] chunk = new byte[64 * 1024];
            int left = size;
            while (left > 0) {
                int n = Math.min(left, chunk.length);
                out.write(chunk, 0, n);
                left -= n;
            }
        }
    }

    /** Tout est permis sauf ce qui contient « /interne/ ». */
    private RemotePhotoFetcher fetcher() {
        return new RemotePhotoFetcher(
                client,
                url ->
                        url.contains("/interne/")
                                ? Optional.of("adresse interne")
                                : Optional.empty());
    }

    @Test
    void telecharge_une_image() throws Exception {
        Optional<RemotePhotoFetcher.Photo> photo = fetcher().fetch(base + "/photo.jpg");

        assertThat(photo).isPresent();
        assertThat(photo.get().bytes()).hasSize(3);
        assertThat(photo.get().contentType()).isEqualTo("image/jpeg");
    }

    @Test
    void ce_qui_n_est_pas_une_image_n_est_pas_garde() throws Exception {
        assertThat(fetcher().fetch(base + "/page")).isEmpty();
    }

    @Test
    void image_trop_lourde_refusee() throws Exception {
        assertThat(fetcher().fetch(base + "/grosse.jpg")).isEmpty();
    }

    @Test
    void redirection_vers_le_reseau_interne_refusee() {
        assertThatThrownBy(() -> fetcher().fetch(base + "/redirige"))
                .isInstanceOf(RemotePhotoFetcher.RefusedLink.class)
                .hasMessageContaining("adresse interne");
    }

    @Test
    void trop_de_redirections_abandonne() throws Exception {
        assertThat(fetcher().fetch(base + "/boucle")).isEmpty();
    }

    @Test
    void regles_par_defaut_https_seulement_et_jamais_la_boucle_locale() {
        RemotePhotoFetcher real = new RemotePhotoFetcher();

        assertThatThrownBy(() -> real.fetch(base + "/photo.jpg"))
                .isInstanceOf(RemotePhotoFetcher.RefusedLink.class)
                .hasMessageContaining("https");
        assertThatThrownBy(() -> real.fetch("https://127.0.0.1/photo.jpg"))
                .isInstanceOf(RemotePhotoFetcher.RefusedLink.class)
                .hasMessageContaining("adresse interne");
    }

    @Test
    void type_de_contenu_normalise() {
        assertThat(RemotePhotoFetcher.contentType("Image/JPG; q=1")).isEqualTo("image/jpeg");
        assertThat(RemotePhotoFetcher.contentType("image/png")).isEqualTo("image/png");
    }
}
