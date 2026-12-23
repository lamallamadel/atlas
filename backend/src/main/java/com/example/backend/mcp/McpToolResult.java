package com.example.backend.mcp;

import java.util.Map;

/** Résultat d'un outil ; une erreur est une phrase que l'assistant peut lire et rapporter. */
public record McpToolResult(Object content, boolean isError) {

    public static McpToolResult of(Object content) {
        return new McpToolResult(content, false);
    }

    public static McpToolResult error(String message) {
        return new McpToolResult(Map.of("erreur", message), true);
    }
}
