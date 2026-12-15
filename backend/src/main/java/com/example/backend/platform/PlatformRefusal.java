package com.example.backend.platform;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/** 403 {@code problem+json} écrit par un intercepteur, avec un code que l'interface sait lire. */
final class PlatformRefusal {

    private PlatformRefusal() {}

    /** {@code code} et {@code detail} sont des constantes du code, sans guillemet à échapper. */
    static void write(HttpServletResponse response, String code, String detail) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter()
                .write(
                        "{\"type\":\"about:blank\",\"title\":\"Forbidden\",\"status\":403,"
                                + "\"code\":\""
                                + code
                                + "\",\"detail\":\""
                                + detail
                                + "\"}");
    }
}
