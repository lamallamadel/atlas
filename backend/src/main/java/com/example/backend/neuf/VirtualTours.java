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

    /** Hébergeurs vidéo acceptés pour la vidéo de l'annonce (pas les visites 3D). */
    private static final Set<String> VIDEO_HOSTS =
            Set.of("youtube.com", "youtube-nocookie.com", "youtu.be", "vimeo.com");

    /** Lien vidéo nettoyé (YouTube ou Vimeo), {@code null} pour effacer ; 400 sinon. */
    public static String checkVideo(String url) {
        String v = check(url);
        if (v == null) {
            return null;
        }
        String host = URI.create(v).getHost().toLowerCase(Locale.ROOT);
        boolean video =
                VIDEO_HOSTS.stream().anyMatch(h -> host.equals(h) || host.endsWith("." + h));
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
