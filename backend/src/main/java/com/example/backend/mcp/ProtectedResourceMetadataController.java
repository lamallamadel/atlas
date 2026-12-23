package com.example.backend.mcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Métadonnées publiques du serveur MCP (RFC 9728) : où se connecter, quelles portées demander. */
@RestController
public class ProtectedResourceMetadataController {

    private final McpAddresses addresses;

    public ProtectedResourceMetadataController(McpAddresses addresses) {
        this.addresses = addresses;
    }

    @GetMapping(McpAddresses.PATH + McpAddresses.METADATA_SUFFIX)
    public Map<String, Object> agency() {
        Map<String, Object> m = metadata(false, "Atlas Immobilier");
        m.put("scopes_supported", List.of(McpChallenge.scopes().split(" ")));
        return m;
    }

    @GetMapping(McpAddresses.PATH + McpAddresses.PLATFORM_SUFFIX + McpAddresses.METADATA_SUFFIX)
    public Map<String, Object> platform() {
        return metadata(true, "Atlas Plateforme");
    }

    private Map<String, Object> metadata(boolean platform, String name) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("resource", addresses.resource(platform));
        m.put("resource_name", name);
        m.put("authorization_servers", List.of(addresses.issuer()));
        m.put("bearer_methods_supported", List.of("header"));
        return m;
    }
}
