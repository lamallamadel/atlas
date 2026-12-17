package com.example.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServer;

/** MockMvc ne passe pas par Tomcat : la limite de langues se vérifie sur un vrai serveur. */
class TomcatLocaleConfigTest {

    private static final String FOURTEEN_LANGUAGES =
            "fr-FR,fr;q=0.9,en-US;q=0.8,en;q=0.7,ar;q=0.6,es;q=0.5,de;q=0.4,it;q=0.3,pt;q=0.2,"
                    + "nl;q=0.1,sv;q=0.1,da;q=0.1,fi;q=0.1,pl;q=0.1";

    @Test
    void aBrowserWithFourteenLanguagesIsServed() throws Exception {
        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory(0);
        new TomcatLocaleConfig().localeCountCustomizer().customize(factory);
        WebServer server =
                factory.getWebServer(
                        context ->
                                context.addServlet("langue", new FirstLocale()).addMapping("/"));
        server.start();
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> response =
                    client.send(
                            HttpRequest.newBuilder(
                                            URI.create("http://localhost:" + server.getPort()))
                                    .header("Accept-Language", FOURTEEN_LANGUAGES)
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isEqualTo("fr-FR");
        } finally {
            server.stop();
        }
    }

    private static final class FirstLocale extends HttpServlet {
        @Override
        protected void doGet(HttpServletRequest request, HttpServletResponse response)
                throws IOException {
            response.getWriter().print(request.getLocale().toLanguageTag());
        }
    }
}
