package com.example.backend.mcp;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.oauthapps.McpAssistant;
import com.example.backend.oauthapps.OAuthApp;
import com.example.backend.oauthapps.OAuthAppService;
import com.example.backend.oauthapps.OAuthGrantService;
import com.example.backend.oauthapps.OAuthGrantService.GrantView;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Assistants connectés à l'agence (SF-29, lot 3) : l'administrateur connecte et coupe, chaque
 * membre lit de quoi brancher le sien et retire son propre accès.
 */
@RestController
@RequestMapping("/api/v1/integrations/mcp")
@RequiresFeature(Feature.ADDON_MCP)
public class McpConnectionController {

    /** Un assistant connecté ; aucun secret n'existe pour ces clients. */
    public record Connection(
            Long id,
            McpAssistant assistant,
            String name,
            String clientId,
            long members,
            LocalDateTime createdAt) {}

    public record Overview(String serverUrl, List<Connection> connections) {}

    /**
     * @param redirectUri adresse propre au connecteur, pour ChatGPT seulement
     * @param transferAccepted accord sur l'envoi des données chez l'éditeur, hors du Maroc
     */
    public record ConnectRequest(
            McpAssistant assistant, String redirectUri, Boolean transferAccepted) {}

    private final OAuthAppService apps;
    private final OAuthGrantService grants;
    private final McpAddresses addresses;

    public McpConnectionController(
            OAuthAppService apps, OAuthGrantService grants, McpAddresses addresses) {
        this.apps = apps;
        this.grants = grants;
        this.addresses = addresses;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    public Overview overview() {
        return new Overview(
                addresses.resource(false),
                apps.listMcp(org()).stream().map(this::view).toList());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Connection> connect(@RequestBody ConnectRequest body) {
        if (body.assistant() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "MCP_ASSISTANT_REQUIRED: choisissez un assistant.");
        }
        if (!Boolean.TRUE.equals(body.transferAccepted())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "MCP_TRANSFER_REQUIRED: acceptez que des données de l'agence partent chez"
                            + " l'éditeur de l'assistant.");
        }
        OAuthApp app = apps.createMcp(org(), body.assistant(), body.redirectUri());
        return ResponseEntity.status(HttpStatus.CREATED).body(view(app));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> disconnect(@PathVariable Long id) {
        apps.deleteMcp(org(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/grants/mine")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    public List<GrantView> mine() {
        return assistantsOnly(grants.ofMember(org(), me()));
    }

    @DeleteMapping("/grants/mine/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    public ResponseEntity<Void> revokeMine(@PathVariable Long id) {
        require(mine(), id);
        grants.revokeOwn(org(), me(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/grants")
    @PreAuthorize("hasRole('ADMIN')")
    public List<GrantView> all() {
        return assistantsOnly(grants.ofAgency(org()));
    }

    @DeleteMapping("/grants/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> revoke(@PathVariable Long id) {
        require(all(), id);
        grants.revokeByAdmin(org(), id);
        return ResponseEntity.noContent().build();
    }

    /** Les applications tierces (SF-28) ont leur propre écran. */
    private List<GrantView> assistantsOnly(List<GrantView> all) {
        Set<Long> connected =
                apps.listMcp(org()).stream().map(OAuthApp::getId).collect(Collectors.toSet());
        return all.stream().filter(g -> connected.contains(g.appId())).toList();
    }

    private static void require(List<GrantView> visible, Long id) {
        if (visible.stream().noneMatch(g -> g.id().equals(id))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "OAUTH_GRANT_NOT_FOUND");
        }
    }

    private Connection view(OAuthApp app) {
        return new Connection(
                app.getId(),
                app.getAssistant(),
                app.getName(),
                app.getClientId(),
                apps.activeGrants(app.getOrgId(), app.getId()),
                app.getCreatedAt());
    }

    private static String org() {
        return TenantContext.getOrgId();
    }

    private static String me() {
        return CurrentUser.id()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
}
