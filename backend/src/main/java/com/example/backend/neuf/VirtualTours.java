package com.example.backend.neuf;

import java.net.URI;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Liens de visite virtuelle 3D : seuls des hébergeurs connus, en https, sont acceptés, parce que la
 * page publique les affiche dans un cadre intégré (iframe) ; une adresse quelconque y ferait
 * charger n'importe quel site.
 */
public final class VirtualTours {

    /** Hébergeurs de visites 3D et de vidéos acceptés (le domaine et ses sous-domaines). */
    public static final Set<String> HOSTS =
            Set.of(
                    "matterport.com",
                    "kuula.co",
                    "momento360.com",
                    "cloudpano.com",
                    "youtube.com",
                    "youtube-nocookie.com",
                    "youtu.be",
                    "vimeo.com");

    private VirtualTours() {}

    /** Lien nettoyé, {@code null} pour effacer ; 400 si l'adresse n'est pas acceptée. */
    public static String check(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String v = url.trim();
        URI uri;
        try {
            uri = URI.create(v);
        } catch (IllegalArgumentException e) {
            throw refused();
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        boolean allowed = HOSTS.stream().anyMatch(h -> host.equals(h) || host.endsWith("." + h));
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !allowed || v.length() > 1000) {
            throw refused();
        }
        return v;
    }

    /**
     * Lien vidéo nettoyé (YouTube ou Vimeo), {@code null} pour effacer ; 400 sinon. Seules les
     * formes que le lecteur de l'écran sait intégrer (frontend {@code utils/embeds.ts}) sont
     * acceptées : une page de chaîne ou une vitrine Vimeo ne serait jamais lue.
     */
    public static String checkVideo(String url) {
        String v = check(url);
        if (v == null) {
            return null;
        }
        URI uri = URI.create(v);
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath();
        String query = uri.getQuery() == null ? "" : uri.getQuery();
        boolean video =
                switch (host) {
                    case "youtu.be" -> path.matches("/[\\w-]{1,32}");
                    case "youtube.com",
                                    "www.youtube.com",
                                    "m.youtube.com",
                                    "youtube-nocookie.com",
                                    "www.youtube-nocookie.com" ->
                            ("/watch".equals(path) && query.matches("(.*&)?v=[\\w-]{1,32}(&.*)?"))
                                    || path.matches("/(embed|shorts)/[\\w-]{1,32}");
                    case "vimeo.com", "www.vimeo.com" -> path.matches("/\\d+");
                    case "player.vimeo.com" -> path.matches("/video/\\d+");
                    default -> false;
                };
        if (!video) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "VIRTUAL_TOUR_REFUSED: lien vidéo YouTube ou Vimeo attendu.");
        }
        return v;
    }

    private static ResponseStatusException refused() {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "VIRTUAL_TOUR_REFUSED: lien https d'un hébergeur de visites 3D attendu (Matterport,"
                        + " Kuula, Momento360, CloudPano, YouTube ou Vimeo).");
    }
}
