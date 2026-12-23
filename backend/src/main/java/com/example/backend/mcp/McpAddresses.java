package com.example.backend.mcp;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Adresses publiques du serveur MCP : ce que la personne colle dans son assistant. */
@Component
public class McpAddresses {

    /** Chemin du serveur des agences ; celui de la plateforme ajoute {@link #PLATFORM_SUFFIX}. */
    public static final String PATH = "/api/public/mcp";

    public static final String PLATFORM_SUFFIX = "/platform";
    public static final String METADATA_SUFFIX = "/.well-known/oauth-protected-resource";

    private final String resourceUrl;
    private final String issuer;
    private final String appUrl;

    public McpAddresses(
            @Value("${atlas.mcp.resource-url:http://localhost:4200/api/public/mcp}")
                    String resourceUrl,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:}") String issuer,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String appUrl) {
        this.resourceUrl = strip(resourceUrl);
        this.issuer = issuer;
        this.appUrl = strip(appUrl);
    }

    /** Adresse du serveur, aussi destinataire ({@code aud}) des jetons. */
    public String resource(boolean platform) {
        return platform ? resourceUrl + PLATFORM_SUFFIX : resourceUrl;
    }

    public String metadata(boolean platform) {
        return resource(platform) + METADATA_SUFFIX;
    }

    public String issuer() {
        return issuer;
    }

    public String appUrl() {
        return appUrl;
    }

    static boolean isServer(String path) {
        return PATH.equals(path) || isPlatform(path);
    }

    static boolean isPlatform(String path) {
        return (PATH + PLATFORM_SUFFIX).equals(path);
    }

    private static String strip(String url) {
        return url.replaceAll("/+$", "");
    }
}
