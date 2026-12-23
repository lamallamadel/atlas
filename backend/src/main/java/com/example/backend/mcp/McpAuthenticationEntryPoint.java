package com.example.backend.mcp;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/** Jeton illisible ou expiré : sur le serveur MCP, le refus porte l'adresse des métadonnées. */
@Component
public class McpAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final AuthenticationEntryPoint others = new BearerTokenAuthenticationEntryPoint();
    private final McpChallenge challenge;

    public McpAuthenticationEntryPoint(McpChallenge challenge) {
        this.challenge = challenge;
    }

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException, jakarta.servlet.ServletException {
        String path = request.getRequestURI();
        if (McpAddresses.isServer(path)) {
            challenge.unauthorized(
                    response,
                    McpAddresses.isPlatform(path),
                    "TOKEN_INVALID",
                    "Connexion expirée ou invalide : reconnectez l'assistant.");
            return;
        }
        others.commence(request, response, e);
    }
}
