package com.example.backend.mcp;

import java.util.List;
import java.util.Map;

/** Outils permis à l'appelant de la requête en cours. */
public interface McpToolset {

    List<McpTool> list();

    /** Appelé seulement pour un outil de {@link #list()}. */
    McpToolResult call(String name, Map<String, Object> input);
}
