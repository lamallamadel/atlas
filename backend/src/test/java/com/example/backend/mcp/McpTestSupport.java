package com.example.backend.mcp;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.oauthapps.McpAssistant;
import com.example.backend.oauthapps.OAuthApp;
import com.example.backend.oauthapps.OAuthAppService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Appels au serveur MCP avec un jeton tel que Keycloak le délivre à un assistant connecté. */
abstract class McpTestSupport extends BaseBackendE2ETest {

    static final String MCP = "/api/public/mcp";
    static final String ALL =
            "openid offline_access dossiers.read dossiers.write annonces.read appointments.read"
                    + " appointments.write tasks.write reports.read dossiers.assign";
    static final ObjectMapper JSON = new ObjectMapper();

    @Autowired OAuthAppService appService;
    @Autowired McpAddresses addresses;
    @Autowired JwtAuthenticationConverter converter;

    OAuthApp claude(String org) {
        return appService.createMcp(org, McpAssistant.CLAUDE, null);
    }

    Jwt.Builder token(OAuthApp app, String sub, String scope, String... roles) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("mcp-token")
                .header("alg", "none")
                .claim("azp", app.getClientId())
                .claim("app_org_id", app.getOrgId())
                .claim("org_id", app.getOrgId())
                .audience(List.of(addresses.resource(false)))
                .claim("scope", scope)
                .claim("sub", sub)
                .claim("name", "Nadia Agent")
                .claim("preferred_username", sub)
                .claim("realm_access", Map.of("roles", List.of(roles)))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900));
    }

    Jwt agent(OAuthApp app) {
        return token(app, "membre-1", ALL, "AGENT").build();
    }

    ResultActions send(MockHttpServletRequestBuilder request, Jwt token) throws Exception {
        if (token != null) {
            request.with(
                    SecurityMockMvcRequestPostProcessors.jwt()
                            .jwt(token)
                            .authorities(j -> converter.convert(j).getAuthorities()));
        }
        return mockMvc.perform(request);
    }

    static MockHttpServletRequestBuilder rpc(String path, String method, String params) {
        return post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .header("MCP-Protocol-Version", "2025-11-25")
                .content(
                        "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\""
                                + method
                                + "\",\"params\":"
                                + params
                                + "}");
    }

    ResultActions list(Jwt token) throws Exception {
        return send(rpc(MCP, "tools/list", "{}"), token);
    }

    List<String> toolNames(Jwt token) throws Exception {
        List<String> names = new ArrayList<>();
        body(list(token)).path("result").path("tools").forEach(t -> names.add(t.path("name").asText()));
        return names;
    }

    ResultActions callTool(Jwt token, String name, String arguments) throws Exception {
        return send(
                rpc(
                        MCP,
                        "tools/call",
                        "{\"name\":\"" + name + "\",\"arguments\":" + arguments + "}"),
                token);
    }

    /** Résultat structuré d'un outil. */
    JsonNode result(Jwt token, String name, String arguments) throws Exception {
        return body(callTool(token, name, arguments)).path("result");
    }

    static JsonNode body(ResultActions actions) throws Exception {
        return JSON.readTree(
                actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
