package com.example.backend.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.oauthapps.OAuthScope;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Les deux époques du protocole MCP (SF-29) : par requête (2026-07-28) et par initialize. */
class McpProtocolTest {

    private static final String MODERN = "2026-07-28";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final McpProtocol protocol =
            new McpProtocol(JSON, "Atlas", "Outils d'Atlas.", "https://atlas.example");

    private final McpToolset tools =
            new McpToolset() {
                @Override
                public List<McpTool> list() {
                    return List.of(
                            new McpTool(
                                    "lire",
                                    "Lire",
                                    "Lit.",
                                    Map.of("type", "object"),
                                    OAuthScope.DOSSIERS_READ,
                                    true),
                            new McpTool(
                                    "écrire",
                                    "Écrire",
                                    "Écrit.",
                                    Map.of("type", "object"),
                                    OAuthScope.DOSSIERS_WRITE,
                                    false));
                }

                @Override
                public McpToolResult call(String name, Map<String, Object> input) {
                    if ("écrire".equals(name)) {
                        throw new IllegalStateException("détail interne");
                    }
                    return input.containsKey("refus")
                            ? McpToolResult.error("Refusé.")
                            : McpToolResult.of(Map.of("reçu", input));
                }
            };

    private static McpHeaders headers(String version, String method, String name) {
        return new McpHeaders(version, method, name, null);
    }

    private McpAnswer modern(String method, String params) throws Exception {
        JsonNode p = JSON.readTree(params);
        ((com.fasterxml.jackson.databind.node.ObjectNode) p)
                .putObject("_meta")
                .put("io.modelcontextprotocol/protocolVersion", MODERN);
        String name = p.path("name").asText(null);
        return protocol.handle(
                JSON.createObjectNode()
                        .put("jsonrpc", "2.0")
                        .put("id", 7)
                        .put("method", method)
                        .set("params", p),
                headers(MODERN, method, encoded(name)),
                tools);
    }

    private static String encoded(String name) {
        return name == null || name.chars().allMatch(c -> c < 128)
                ? name
                : "=?base64?"
                        + Base64.getEncoder()
                                .encodeToString(name.getBytes(StandardCharsets.UTF_8))
                        + "?=";
    }

    private McpAnswer raw(String body, McpHeaders headers) throws Exception {
        return protocol.handle(JSON.readTree(body), headers, tools);
    }

    private static void error(McpAnswer answer, int status, int code) {
        assertThat(answer.status()).isEqualTo(status);
        assertThat(answer.body().path("error").path("code").asInt()).isEqualTo(code);
        assertThat(answer.body().has("result")).isFalse();
    }

    @Test
    void discoverSaysVersionsCapabilitiesAndIdentity() throws Exception {
        McpAnswer a = modern("server/discover", "{}");
        JsonNode r = a.body().path("result");
        assertThat(a.status()).isEqualTo(200);
        assertThat(a.body().path("id").asInt()).isEqualTo(7);
        assertThat(r.path("resultType").asText()).isEqualTo("complete");
        assertThat(r.path("supportedVersions"))
                .extracting(JsonNode::asText)
                .containsExactly(MODERN, "2025-11-25", "2025-06-18");
        assertThat(r.path("capabilities").has("tools")).isTrue();
        assertThat(r.path("_meta").path("io.modelcontextprotocol/serverInfo").path("name").asText())
                .isEqualTo("Atlas");
        assertThat(r.path("ttlMs").isNumber()).isTrue();
        assertThat(r.path("cacheScope").asText()).isEqualTo("private");
    }

    @Test
    void aLegacyClientInitializesThenGetsItsTools() throws Exception {
        for (String asked : List.of("2025-11-25", "2025-06-18", "2024-11-05")) {
            McpAnswer a =
                    raw(
                            "{\"jsonrpc\":\"2.0\",\"id\":\"a\",\"method\":\"initialize\",\"params\":"
                                    + "{\"protocolVersion\":\""
                                    + asked
                                    + "\",\"capabilities\":{},\"clientInfo\":{\"name\":\"c\"}}}",
                            headers(null, null, null));
            assertThat(a.status()).isEqualTo(200);
            // Version inconnue : la plus récente de l'ancienne époque, au client de décider.
            assertThat(a.body().path("result").path("protocolVersion").asText())
                    .isEqualTo(asked.equals("2024-11-05") ? "2025-11-25" : asked);
            assertThat(a.body().path("result").path("capabilities").has("tools")).isTrue();
            assertThat(a.body().path("result").path("serverInfo").path("name").asText())
                    .isEqualTo("Atlas");
        }
        McpAnswer note =
                raw(
                        "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}",
                        headers("2025-11-25", null, null));
        assertThat(note.status()).isEqualTo(202);
        assertThat(note.body()).isNull();
        McpAnswer list =
                raw(
                        "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}",
                        headers("2025-11-25", null, null));
        assertThat(list.body().path("result").path("tools")).hasSize(2);
        assertThat(
                        raw(
                                        "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"ping\"}",
                                        headers(null, null, null))
                                .body()
                                .path("result")
                                .isObject())
                .isTrue();
    }

    @Test
    void theListTellsReadsFromWrites() throws Exception {
        JsonNode r = modern("tools/list", "{}").body().path("result");
        assertThat(r.path("cacheScope").asText()).isEqualTo("private");
        assertThat(r.path("ttlMs").isNumber()).isTrue();
        JsonNode read = r.path("tools").get(0);
        assertThat(read.path("title").asText()).isEqualTo("Lire");
        assertThat(read.path("inputSchema").path("type").asText()).isEqualTo("object");
        assertThat(read.path("annotations").path("readOnlyHint").asBoolean()).isTrue();
        JsonNode write = r.path("tools").get(1).path("annotations");
        assertThat(write.path("readOnlyHint").asBoolean(true)).isFalse();
        assertThat(write.path("destructiveHint").asBoolean(true)).isFalse();
        assertThat(write.path("openWorldHint").asBoolean(true)).isFalse();
    }

    @Test
    void aCallAnswersInTextAndStructure() throws Exception {
        JsonNode r =
                modern("tools/call", "{\"name\":\"lire\",\"arguments\":{\"id\":4}}")
                        .body()
                        .path("result");
        assertThat(r.path("isError").asBoolean()).isFalse();
        assertThat(r.path("structuredContent").path("reçu").path("id").asInt()).isEqualTo(4);
        assertThat(JSON.readTree(r.path("content").get(0).path("text").asText()))
                .isEqualTo(r.path("structuredContent"));
    }

    @Test
    void aFailingToolIsAResultTheModelCanRead_withoutInternalDetail() throws Exception {
        McpAnswer refused =
                modern("tools/call", "{\"name\":\"lire\",\"arguments\":{\"refus\":true}}");
        assertThat(refused.status()).isEqualTo(200);
        assertThat(refused.body().path("result").path("isError").asBoolean()).isTrue();
        assertThat(refused.body().toString()).contains("Refusé.");

        McpAnswer broken = modern("tools/call", "{\"name\":\"écrire\"}");
        assertThat(broken.status()).isEqualTo(200);
        assertThat(broken.body().path("result").path("isError").asBoolean()).isTrue();
        assertThat(broken.body().toString()).doesNotContain("détail interne");
    }

    @Test
    void unknownToolOrMethod() throws Exception {
        error(modern("tools/call", "{\"name\":\"inconnu\"}"), 200, -32602);
        error(modern("resources/list", "{}"), 404, -32601);
        error(
                raw(
                        "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"resources/list\"}",
                        headers("2025-11-25", null, null)),
                200,
                -32601);
    }

    @Test
    void anUnknownVersionGetsTheSupportedOnes() throws Exception {
        McpAnswer a =
                raw(
                        "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\",\"params\":{\"_meta\":"
                                + "{\"io.modelcontextprotocol/protocolVersion\":\"2099-01-01\"}}}",
                        headers("2099-01-01", "tools/list", null));
        error(a, 400, -32022);
        assertThat(a.body().path("error").path("data").path("supported")).hasSize(3);
        assertThat(a.body().path("error").path("data").path("requested").asText())
                .isEqualTo("2099-01-01");
        error(
                raw(
                        "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}",
                        headers("1999-01-01", null, null)),
                400,
                -32022);
    }

    @Test
    void modernHeadersMustMatchTheBody() throws Exception {
        String call =
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"lire\","
                        + "\"_meta\":{\"io.modelcontextprotocol/protocolVersion\":\"2026-07-28\"}}}";
        for (McpHeaders bad :
                List.of(
                        headers(null, "tools/call", "lire"),
                        headers("2025-11-25", "tools/call", "lire"),
                        headers(MODERN, null, "lire"),
                        headers(MODERN, "tools/list", "lire"),
                        headers(MODERN, "tools/call", null),
                        headers(MODERN, "tools/call", "autre"),
                        headers(MODERN, "tools/call", "=?base64?%%%?="))) {
            error(raw(call, bad), 400, -32020);
        }
        // En-tête moderne sans la version dans le corps.
        error(
                raw(
                        "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}",
                        headers(MODERN, "tools/list", null)),
                400,
                -32020);
    }

    @Test
    void whatIsNotASingleRequestIsRefused() throws Exception {
        error(raw("[]", headers(null, null, null)), 400, -32600);
        error(raw("{\"id\":1}", headers(null, null, null)), 400, -32600);
        error(protocol.handle(null, headers(null, null, null), tools), 400, -32700);
        // Une réponse du client à une demande jamais faite : acceptée, sans effet.
        assertThat(
                        raw(
                                        "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}",
                                        headers(null, null, null))
                                .status())
                .isEqualTo(202);
    }

    @Test
    void aForeignPageCannotCallTheServer() throws Exception {
        String list = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}";
        assertThat(raw(list, new McpHeaders(null, null, null, "https://evil.example")).status())
                .isEqualTo(403);
        assertThat(raw(list, new McpHeaders(null, null, null, "https://atlas.example")).status())
                .isEqualTo(200);
    }
}
