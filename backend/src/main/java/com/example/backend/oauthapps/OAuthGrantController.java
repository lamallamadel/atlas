package com.example.backend.oauthapps;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Autorisations données aux applications (SF-28, § 8) : chaque membre voit et retire les siennes ;
 * l'administrateur voit et retire toutes celles de l'agence, et rouvre le mode serveur à serveur.
 */
@RestController
@RequestMapping("/api/v1")
@RequiresFeature(Feature.ADDON_PUBLIC_API)
public class OAuthGrantController {

    private final OAuthGrantService service;

    public OAuthGrantController(OAuthGrantService service) {
        this.service = service;
    }

    @GetMapping("/oauth-grants/mine")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    public List<OAuthGrantService.GrantView> mine() {
        return service.ofMember(TenantContext.getOrgId(), me(), isAdmin());
    }

    private static boolean isAdmin() {
        var auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext()
                        .getAuthentication();
        return auth != null
                && auth.getAuthorities().stream()
                        .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    /** Portées de l'accès pour l'agence ; vide : toutes celles de l'application. */
    public record AgencyAccessRequest(List<String> scopes) {}

    @DeleteMapping("/oauth-grants/mine/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    public ResponseEntity<Void> revokeMine(@PathVariable Long id) {
        service.revokeOwn(TenantContext.getOrgId(), me(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/developer/oauth-grants")
    @PreAuthorize("hasRole('ADMIN')")
    public List<OAuthGrantService.GrantView> agency() {
        return service.ofAgency(TenantContext.getOrgId());
    }

    @DeleteMapping("/developer/oauth-grants/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> revoke(@PathVariable Long id) {
        service.revokeByAdmin(TenantContext.getOrgId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/developer/oauth-apps/{id}/agency-access")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<OAuthGrantService.GrantView> allowAgency(
            @PathVariable Long id,
            @org.springframework.web.bind.annotation.RequestBody(required = false)
                    AgencyAccessRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        service.allowAgency(
                                TenantContext.getOrgId(),
                                id,
                                request == null ? null : request.scopes()));
    }

    private static String me() {
        return CurrentUser.id()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
}
