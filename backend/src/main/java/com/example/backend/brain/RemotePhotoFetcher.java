package com.example.backend.brain;

import com.example.backend.service.WebhookTargets;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Télécharge une photo importée par lien pour l'envoyer au modèle de vision comme image (SF-10,
 * EX-IA-005).
 *
 * <p>Cerebras, Mistral et Ollama ne lisent pas une image par adresse : sans ce téléchargement, une
 * photo importée par lien n'était analysée qu'avec OpenAI ou Claude. Le serveur appelle ici une
 * adresse venue d'une annonce, donc :
 *
 * <ul>
 *   <li>https seulement, et jamais le réseau interne (mêmes règles que les webhooks sortants),
 *       contrôlé avant chaque requête, redirections comprises (au plus {@value #MAX_REDIRECTS}) ;
 *   <li>une image (JPEG, PNG, WebP ou GIF) d'au plus {@value #MAX_BYTES} octets, lue en {@value
 *       #TIMEOUT_SECONDS} secondes au plus ;
 *   <li>rien n'est gardé : l'image ne vit que le temps de l'appel au brain.
 * </ul>
 */
@Component
public class RemotePhotoFetcher {

    private static final Logger log = LoggerFactory.getLogger(RemotePhotoFetcher.class);

    /** Même plafond que le brain ({@code VISION_MAX_IMAGE_BYTES}). */
    static final int MAX_BYTES = 10 * 1024 * 1024;

    static final int MAX_REDIRECTS = 3;
    static final int TIMEOUT_SECONDS = 15;
    static final Set<String> IMAGE_TYPES =
            Set.of("image/jpeg", "image/png", "image/webp", "image/gif");

    /** Photo téléchargée, prête à partir en base64. */
    public record Photo(byte[] bytes, String contentType) {}

    /** Adresse refusée (réseau interne, autre schéma que https) : on ne la suit pas. */
    public static class RefusedLink extends Exception {
        public RefusedLink(String reason) {
            super(reason);
        }
    }

    private final HttpClient client;
    private final Function<String, Optional<String>> refusal;

    public RemotePhotoFetcher() {
        this(
                HttpClient.newBuilder()
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .connectTimeout(Duration.ofSeconds(TIMEOUT_SECONDS))
                        .build(),
                url -> {
                    if (url == null || !url.toLowerCase(Locale.ROOT).startsWith("https://")) {
                        return Optional.of("seul https est permis");
                    }
                    // Un nom qu'on ne sait pas résoudre n'est pas refusé : le téléchargement
                    // échoue et le lien part tel quel, comme avant.
                    return WebhookTargets.refusal(url, false);
                });
    }

    /** Pour les tests : client et contrôle des adresses fournis. */
    RemotePhotoFetcher(HttpClient client, Function<String, Optional<String>> refusal) {
        this.client = client;
        this.refusal = refusal;
    }

    /**
     * La photo, ou vide si elle n'a pas pu être lue (réseau, taille, type) : l'appelant envoie
     * alors le lien tel quel, que seuls certains moteurs savent lire.
     *
     * @throws RefusedLink si l'adresse, ou une redirection, vise le réseau interne
     */
    public Optional<Photo> fetch(String url) throws RefusedLink {
        String current = url;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            Optional<String> refused = refusal.apply(current);
            if (refused.isPresent()) {
                throw new RefusedLink("Lien de photo refusé (" + refused.get() + ")");
            }
            HttpResponse<InputStream> response;
            try {
                response =
                        client.send(
                                HttpRequest.newBuilder(URI.create(current))
                                        .timeout(Duration.ofSeconds(TIMEOUT_SECONDS))
                                        .header("Accept", "image/*")
                                        .GET()
                                        .build(),
                                HttpResponse.BodyHandlers.ofInputStream());
            } catch (IllegalArgumentException | IOException e) {
                log.info("Photo par lien illisible : {}", e.getClass().getSimpleName());
                return Optional.empty();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Optional.empty();
            }
            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                close(response.body());
                Optional<String> location = response.headers().firstValue("Location");
                if (location.isEmpty()) {
                    return Optional.empty();
                }
                try {
                    current = URI.create(current).resolve(location.get()).toString();
                } catch (IllegalArgumentException e) {
                    return Optional.empty();
                }
                continue;
            }
            return read(response);
        }
        log.info("Photo par lien : trop de redirections");
        return Optional.empty();
    }

    private static Optional<Photo> read(HttpResponse<InputStream> response) {
        try (InputStream body = response.body()) {
            if (response.statusCode() != 200) {
                return Optional.empty();
            }
            String type = contentType(response.headers().firstValue("Content-Type").orElse(""));
            if (!IMAGE_TYPES.contains(type)) {
                return Optional.empty();
            }
            long declared = response.headers().firstValueAsLong("Content-Length").orElse(-1);
            if (declared > MAX_BYTES) {
                return Optional.empty();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[64 * 1024];
            int total = 0;
            int n;
            while ((n = body.read(buffer)) != -1) {
                total += n;
                if (total > MAX_BYTES) {
                    return Optional.empty();
                }
                out.write(buffer, 0, n);
            }
            return total == 0 ? Optional.empty() : Optional.of(new Photo(out.toByteArray(), type));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    static String contentType(String header) {
        int semi = header.indexOf(';');
        String bare = semi >= 0 ? header.substring(0, semi) : header;
        String type = bare.trim().toLowerCase(Locale.ROOT);
        return type.equals("image/jpg") ? "image/jpeg" : type;
    }

    private static void close(InputStream body) {
        try {
            body.close();
        } catch (IOException ignored) {
            // rien à faire
        }
    }
}
