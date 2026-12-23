package com.example.backend.mcp;

import com.example.backend.oauthapps.OAuthScope;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Refus d'accès au serveur MCP : l'en-tête {@code WWW-Authenticate} dit à l'assistant où trouver le
 * serveur d'autorisation (RFC 9728) et quelles portées demander. Sans lui, Claude ne propose pas de
 * se connecter.
 */
@Component
public class McpChallenge {

    private final McpAddresses addresses;

    public McpChallenge(McpAddresses addresses) {
        this.addresses = addresses;
    }

    /** Portées à demander d'emblée : toutes celles d'un assistant. */
    static String scopes() {
        return Arrays.stream(OAuthScope.values())
                .filter(s -> s != OAuthScope.WEBHOOKS_MANAGE)
                .map(OAuthScope::value)
                .collect(Collectors.joining(" "));
    }

    void unauthorized(HttpServletResponse response, boolean platform, String code, String message)
            throws IOException {
        String header = "Bearer resource_metadata=\"" + addresses.metadata(platform) + "\"";
        if (!platform) {
            header += ", scope=\"" + scopes() + "\"";
        }
        if (code != null) {
            header += ", error=\"invalid_token\"";
        }
        response.setHeader("WWW-Authenticate", header);
        write(response, 401, code == null ? "UNAUTHORIZED" : code, message);
    }

    /** Portée manquante : l'assistant redemande l'accord de la personne. */
    void insufficientScope(HttpServletResponse response, OAuthScope scope) throws IOException {
        response.setHeader(
                "WWW-Authenticate",
                "Bearer error=\"insufficient_scope\", scope=\""
                        + scope.value()
                        + "\", resource_metadata=\""
                        + addresses.metadata(false)
                        + "\"");
        write(
                response,
                403,
                "OAUTH_SCOPE_REQUIRED",
                "Accès « " + scope.label() + " » non accordé à cet assistant.");
    }

    static void write(HttpServletResponse response, int status, String code, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter()
                .write("{\"error\":\"" + code + "\",\"message\":\"" + message + "\"}");
    }
}
