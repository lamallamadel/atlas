package com.example.backend.oauthapps;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Applications privées de l'agence (SF-28, § 8) : réservé à l'administrateur. */
@RestController
@RequestMapping("/api/v1/developer/oauth-apps")
@PreAuthorize("hasRole('ADMIN')")
@RequiresFeature(Feature.ADDON_PUBLIC_API)
public class OAuthAppController {

    public record ScopeView(String value, String label) {
        static ScopeView of(OAuthScope scope) {
            return new ScopeView(scope.value(), scope.label());
        }
    }

    public record AppView(
            Long id,
            String clientId,
            String name,
            String description,
            List<String> redirectUris,
            List<ScopeView> scopes,
            long activeGrants,
            LocalDateTime createdAt,
            String createdBy,
            LocalDateTime secretRotatedAt,
            LocalDateTime previousSecretUntil,
            boolean membersAllowed) {}

    /** La seule réponse qui porte le secret : il n'est plus jamais montré ensuite. */
    public record AppWithSecret(AppView app, String clientSecret) {}

    private final OAuthAppService service;

    public OAuthAppController(OAuthAppService service) {
        this.service = service;
    }

    @GetMapping("/scopes")
    public List<ScopeView> scopes() {
        return Arrays.stream(OAuthScope.values())
                .filter(s -> !s.assistantOnly())
                .map(ScopeView::of)
                .toList();
    }

    @GetMapping
    public List<AppView> list() {
        String orgId = TenantContext.getOrgId();
        return service.list(orgId).stream().map(a -> view(orgId, a)).toList();
    }

    @PostMapping
    public ResponseEntity<AppWithSecret> create(@RequestBody OAuthAppService.AppRequest request) {
        String orgId = TenantContext.getOrgId();
        OAuthAppService.Created created = service.create(orgId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new AppWithSecret(view(orgId, created.app()), created.clientSecret()));
    }

    @PatchMapping("/{id}")
    public AppView update(@PathVariable Long id, @RequestBody OAuthAppService.AppRequest request) {
        String orgId = TenantContext.getOrgId();
        return view(orgId, service.update(orgId, id, request));
    }

    /** Nouveau secret ; l'ancien vaut encore 24 h, sauf {@code keepPrevious=false} (EX-OAU-003). */
    @PostMapping("/{id}/secret")
    public AppWithSecret rotateSecret(
            @PathVariable Long id,
            @RequestParam(name = "keepPrevious", defaultValue = "true") boolean keepPrevious) {
        String orgId = TenantContext.getOrgId();
        OAuthAppService.Created rotated = service.rotateSecret(orgId, id, keepPrevious);
        return new AppWithSecret(view(orgId, rotated.app()), rotated.clientSecret());
    }

    /** L'ancien secret cesse aussitôt de valoir. */
    @DeleteMapping("/{id}/secret/previous")
    public AppView endPreviousSecret(@PathVariable Long id) {
        String orgId = TenantContext.getOrgId();
        return view(orgId, service.endPreviousSecret(orgId, id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(TenantContext.getOrgId(), id);
        return ResponseEntity.noContent().build();
    }

    private AppView view(String orgId, OAuthApp app) {
        return view(service, orgId, app);
    }

    /** Fiche d'application vue par l'administrateur ; sans secret. */
    static AppView view(OAuthAppService service, String orgId, OAuthApp app) {
        return new AppView(
                app.getId(),
                app.getClientId(),
                app.getName(),
                app.getDescription(),
                app.redirectUriList(),
                app.scopeSet().stream().map(ScopeView::of).toList(),
                app.getId() == null ? 0 : service.activeGrants(orgId, app.getId()),
                app.getCreatedAt(),
                app.getCreatedBy(),
                app.getSecretRotatedAt(),
                app.getPreviousSecretUntil(),
                app.getId() != null && service.isAllowedForMembers(orgId, app.getId()));
    }
}
