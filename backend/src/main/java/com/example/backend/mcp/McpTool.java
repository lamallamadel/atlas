package com.example.backend.mcp;

import com.example.backend.oauthapps.OAuthScope;
import java.util.Map;

/**
 * Outil offert à un assistant connecté.
 *
 * @param scope portée à accorder ; {@code null} pour la connexion plateforme, où le rôle décide
 * @param readOnly faux pour un outil qui écrit : l'assistant demande alors l'accord de la personne
 */
public record McpTool(
        String name,
        String title,
        String description,
        Map<String, Object> inputSchema,
        OAuthScope scope,
        boolean readOnly) {}
