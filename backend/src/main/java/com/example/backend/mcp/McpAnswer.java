package com.example.backend.mcp;

import com.fasterxml.jackson.databind.JsonNode;

/** Réponse HTTP du serveur MCP ; sans corps pour une notification. */
public record McpAnswer(int status, JsonNode body) {}
