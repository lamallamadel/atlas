package com.example.backend.oauthapps;

import java.util.List;

/** Assistants qu'une agence peut connecter (SF-29, D-MCP-08), avec leurs adresses de retour. */
public enum McpAssistant {
    CLAUDE("Claude", List.of("https://claude.ai/api/mcp/auth_callback")),
    /** Sans port : Keycloak accepte alors n'importe lequel (RFC 8252). */
    CLAUDE_CODE("Claude Code", List.of("http://localhost/callback", "http://127.0.0.1/callback")),
    CHATGPT("ChatGPT", List.of("https://chatgpt.com/connector_platform_oauth_redirect"));

    private final String label;
    private final List<String> redirectUris;

    McpAssistant(String label, List<String> redirectUris) {
        this.label = label;
        this.redirectUris = redirectUris;
    }

    public String label() {
        return label;
    }

    public List<String> redirectUris() {
        return redirectUris;
    }
}
