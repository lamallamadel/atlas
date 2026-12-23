package com.example.backend.mcp;

import jakarta.servlet.http.HttpServletRequest;

/** En-têtes que le protocole MCP compare au corps de la requête. */
public record McpHeaders(String protocolVersion, String method, String name, String origin) {

    static McpHeaders of(HttpServletRequest request) {
        return new McpHeaders(
                request.getHeader("MCP-Protocol-Version"),
                request.getHeader("Mcp-Method"),
                request.getHeader("Mcp-Name"),
                request.getHeader("Origin"));
    }
}
