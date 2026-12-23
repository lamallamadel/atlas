package com.example.backend.mcp;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Protocole MCP sur HTTP, sans session ni flux (SF-29), pour les deux époques : « moderne »
 * (révision 2026-07-28, version dans chaque requête) et « ancienne » (poignée de main {@code
 * initialize}). Seuls les outils sont offerts.
 */
final class McpProtocol {

    static final String MODERN = "2026-07-28";
    static final List<String> LEGACY = List.of("2025-11-25", "2025-06-18");
    static final List<String> SUPPORTED = List.of(MODERN, LEGACY.get(0), LEGACY.get(1));

    static final int PARSE_ERROR = -32700;
    static final int INVALID_REQUEST = -32600;
    static final int METHOD_NOT_FOUND = -32601;
    static final int INVALID_PARAMS = -32602;
    static final int HEADER_MISMATCH = -32020;
    static final int UNSUPPORTED_VERSION = -32022;

    private static final Logger log = LoggerFactory.getLogger(McpProtocol.class);
    private static final String META_VERSION = "io.modelcontextprotocol/protocolVersion";
    private static final String META_SERVER = "io.modelcontextprotocol/serverInfo";
    private static final long CACHE_MS = 300_000;
    private static final TypeReference<Map<String, Object>> ARGUMENTS = new TypeReference<>() {};

    private final ObjectMapper json;
    private final String serverName;
    private final String instructions;
    private final String ownOrigin;

    McpProtocol(ObjectMapper json, String serverName, String instructions, String ownOrigin) {
        this.json = json;
        this.serverName = serverName;
        this.instructions = instructions;
        this.ownOrigin = ownOrigin;
    }

    /** Traite un message ; {@code message} est {@code null} si le corps n'est pas du JSON. */
    McpAnswer handle(JsonNode message, McpHeaders headers, McpToolset tools) {
        // Une page web étrangère ne doit pas pouvoir appeler le serveur (rebond DNS).
        if (headers.origin() != null && !headers.origin().equalsIgnoreCase(ownOrigin)) {
            return failure(403, null, INVALID_REQUEST, "Origin refusée.", null);
        }
        if (message == null) {
            return failure(400, null, PARSE_ERROR, "Corps JSON illisible.", null);
        }
        if (message.isObject() && !message.has("method") && message.has("id")
                && (message.has("result") || message.has("error"))) {
            return new McpAnswer(202, null);
        }
        if (!message.isObject() || !message.path("method").isTextual()) {
            return failure(400, null, INVALID_REQUEST, "Une seule requête JSON-RPC attendue.", null);
        }
        JsonNode id = message.get("id");
        if (id == null || id.isNull()) {
            return new McpAnswer(202, null);
        }
        String method = message.path("method").asText();
        JsonNode params = message.path("params");
        String asked = params.path("_meta").path(META_VERSION).asText(null);

        McpAnswer refusal = checkVersion(id, method, params, asked, headers);
        if (refusal != null) {
            return refusal;
        }
        boolean modern = asked != null;
        return switch (method) {
            case "initialize" -> modern ? unknown(id, method, true) : initialize(id, params);
            case "ping" -> modern ? unknown(id, method, true) : ok(id, json.createObjectNode());
            case "server/discover" -> modern ? discover(id) : unknown(id, method, false);
            case "tools/list" -> list(id, modern, tools);
            case "tools/call" -> call(id, params, modern, tools);
            default -> unknown(id, method, modern);
        };
    }

    private McpAnswer checkVersion(
            JsonNode id, String method, JsonNode params, String asked, McpHeaders headers) {
        String header = headers.protocolVersion();
        if (asked == null) {
            if (MODERN.equals(header)) {
                return mismatch(id, "_meta ne porte pas la version de l'en-tête.");
            }
            return header == null || LEGACY.contains(header) || "initialize".equals(method)
                    ? null
                    : unsupported(id, header);
        }
        if (!asked.equals(header)) {
            return mismatch(id, "MCP-Protocol-Version ne correspond pas au corps.");
        }
        if (!MODERN.equals(asked)) {
            return unsupported(id, asked);
        }
        if (!method.equals(headers.method())) {
            return mismatch(id, "Mcp-Method ne correspond pas au corps.");
        }
        if ("tools/call".equals(method)
                && !params.path("name").asText("").equals(decoded(headers.name()))) {
            return mismatch(id, "Mcp-Name ne correspond pas au corps.");
        }
        return null;
    }

    /** Un nom non ASCII arrive sous la forme {@code =?base64?…?=}. */
    private static String decoded(String header) {
        if (header == null || !header.startsWith("=?base64?") || !header.endsWith("?=")
                || header.length() < 11) {
            return header;
        }
        try {
            return new String(
                    Base64.getDecoder().decode(header.substring(9, header.length() - 2)),
                    StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private McpAnswer initialize(JsonNode id, JsonNode params) {
        String asked = params.path("protocolVersion").asText("");
        ObjectNode result = json.createObjectNode();
        result.put("protocolVersion", LEGACY.contains(asked) ? asked : LEGACY.get(0));
        result.putObject("capabilities").putObject("tools");
        result.set("serverInfo", serverInfo());
        result.put("instructions", instructions);
        return ok(id, result);
    }

    private McpAnswer discover(JsonNode id) {
        ObjectNode result = cacheable();
        ArrayNode versions = result.putArray("supportedVersions");
        SUPPORTED.forEach(versions::add);
        result.putObject("capabilities").putObject("tools");
        result.putObject("_meta").set(META_SERVER, serverInfo());
        result.put("instructions", instructions);
        return ok(id, result);
    }

    private McpAnswer list(JsonNode id, boolean modern, McpToolset tools) {
        ObjectNode result = modern ? cacheable() : json.createObjectNode();
        ArrayNode listed = result.putArray("tools");
        for (McpTool tool : tools.list()) {
            ObjectNode node = listed.addObject();
            node.put("name", tool.name());
            node.put("title", tool.title());
            node.put("description", tool.description());
            node.set("inputSchema", json.valueToTree(tool.inputSchema()));
            ObjectNode hints = node.putObject("annotations");
            hints.put("title", tool.title());
            hints.put("readOnlyHint", tool.readOnly());
            hints.put("destructiveHint", false);
            hints.put("openWorldHint", false);
        }
        return ok(id, result);
    }

    private McpAnswer call(JsonNode id, JsonNode params, boolean modern, McpToolset tools) {
        String name = params.path("name").asText("");
        if (tools.list().stream().noneMatch(t -> t.name().equals(name))) {
            return failure(200, id, INVALID_PARAMS, "Outil inconnu ou non permis : " + name, null);
        }
        JsonNode arguments = params.path("arguments");
        if (!arguments.isMissingNode() && !arguments.isNull() && !arguments.isObject()) {
            return failure(200, id, INVALID_PARAMS, "arguments doit être un objet.", null);
        }
        McpToolResult done;
        try {
            done =
                    tools.call(
                            name,
                            arguments.isObject()
                                    ? json.convertValue(arguments, ARGUMENTS)
                                    : Map.of());
        } catch (RuntimeException e) {
            log.warn("Outil MCP {} en échec", name, e);
            done = McpToolResult.error("Atlas n'a pas pu répondre. Réessayez plus tard.");
        }
        JsonNode content = json.valueToTree(done.content());
        ObjectNode result = json.createObjectNode();
        if (modern) {
            result.put("resultType", "complete");
        }
        result.putArray("content").addObject().put("type", "text").put("text", text(content));
        result.set("structuredContent", content);
        result.put("isError", done.isError());
        return ok(id, result);
    }

    private String text(JsonNode content) {
        try {
            return json.writeValueAsString(content);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private ObjectNode cacheable() {
        ObjectNode result = json.createObjectNode();
        result.put("resultType", "complete");
        result.put("ttlMs", CACHE_MS);
        result.put("cacheScope", "private");
        return result;
    }

    private ObjectNode serverInfo() {
        return json.createObjectNode().put("name", serverName).put("version", "1.0.0");
    }

    private McpAnswer ok(JsonNode id, ObjectNode result) {
        ObjectNode body = json.createObjectNode().put("jsonrpc", "2.0");
        body.set("id", id);
        body.set("result", result);
        return new McpAnswer(200, body);
    }

    private McpAnswer unknown(JsonNode id, String method, boolean modern) {
        return failure(
                modern ? 404 : 200, id, METHOD_NOT_FOUND, "Méthode inconnue : " + method, null);
    }

    private McpAnswer mismatch(JsonNode id, String message) {
        return failure(400, id, HEADER_MISMATCH, message, null);
    }

    private McpAnswer unsupported(JsonNode id, String requested) {
        ObjectNode data = json.createObjectNode();
        ArrayNode versions = data.putArray("supported");
        SUPPORTED.forEach(versions::add);
        data.put("requested", requested);
        return failure(400, id, UNSUPPORTED_VERSION, "Unsupported protocol version", data);
    }

    private McpAnswer failure(int status, JsonNode id, int code, String message, JsonNode data) {
        ObjectNode body = json.createObjectNode().put("jsonrpc", "2.0");
        body.set("id", id == null ? json.nullNode() : id);
        ObjectNode error = body.putObject("error").put("code", code).put("message", message);
        if (data != null) {
            error.set("data", data);
        }
        return new McpAnswer(status, body);
    }
}
