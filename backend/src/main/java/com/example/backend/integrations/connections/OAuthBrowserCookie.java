package com.example.backend.integrations.connections;

import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Lie une connexion en cours au navigateur qui l'a demandée (EX-INT-004). Au départ, un secret
 * aléatoire est posé dans un cookie {@code HttpOnly}, {@code SameSite=Lax} ; seule son empreinte
 * est gardée avec l'état. Au retour de l'éditeur, le cookie doit être là : un lien de consentement
 * transmis à quelqu'un d'autre ne relie pas son compte au membre qui a lancé la connexion.
 *
 * <p>{@code Lax} suffit : le retour de l'éditeur est une navigation de premier niveau (GET), qui
 * emporte le cookie. Le chemin couvre l'adresse de retour du socle et l'ancienne de l'agenda.
 */
public final class OAuthBrowserCookie {

    public static final String NAME = "atlas_oauth_browser";
    static final String PATH = "/api/v1/portal";

    private OAuthBrowserCookie() {}

    /** Pose le cookie sur la réponse de la requête en cours ; sans requête, refuse. */
    static void write(String value, boolean secure, Duration validity) {
        currentResponse()
                .addHeader(HttpHeaders.SET_COOKIE, cookie(value, secure, validity).toString());
    }

    /** Efface le cookie : une connexion se termine, réussie ou non. */
    public static void clear(HttpServletResponse response, boolean secure) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie("", secure, Duration.ZERO).toString());
    }

    static ResponseCookie cookie(String value, boolean secure, Duration maxAge) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path(PATH)
                .maxAge(maxAge)
                .build();
    }

    private static HttpServletResponse currentResponse() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servlet
                && servlet.getResponse() != null) {
            return servlet.getResponse();
        }
        throw new IllegalStateException("Une connexion se lance depuis un navigateur.");
    }
}
