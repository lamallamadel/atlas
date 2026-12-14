package com.example.backend.branding;

import com.example.backend.service.CustomDomainService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Domaine propre d'une agence (SF-13, EX-MB-005), sans authentification.
 *
 * <ul>
 *   <li>{@code GET /api/v1/portal/domaines/{host}} : le portail ouvert sur un domaine d'agence
 *       affiche la page de cette agence.
 *   <li>{@code GET /api/v1/portal/domaines/tls?domain=} : question posée par le serveur web avant
 *       d'émettre un certificat à la demande (par exemple {@code ask} de Caddy) ; 200 pour un
 *       domaine vérifié, 404 sinon, pour ne jamais émettre de certificat pour un inconnu.
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/portal/domaines")
@Tag(name = "Public Portals", description = "Domaines propres des agences")
public class PortalDomainController {

    public record AgencyDomain(String domain, String path) {}

    private final CustomDomainService domains;
    private final AgencyBrandService brands;

    public PortalDomainController(CustomDomainService domains, AgencyBrandService brands) {
        this.domains = domains;
        this.brands = brands;
    }

    @GetMapping("/tls")
    @Operation(summary = "Le serveur web peut-il émettre un certificat pour ce domaine ?")
    public ResponseEntity<Void> tls(@RequestParam(name = "domain", required = false) String domain) {
        return domains.servedDomain(domain).isPresent()
                ? ResponseEntity.ok().build()
                : ResponseEntity.notFound().build();
    }

    @GetMapping("/{host}")
    @Operation(summary = "Page de l'agence servie sur ce domaine")
    public ResponseEntity<AgencyDomain> agency(@PathVariable String host) {
        return domains.servedDomain(host)
                .flatMap(
                        m ->
                                brands.brand(m.getOrgId())
                                        .map(AgencyBrand::path)
                                        .map(path -> new AgencyDomain(m.getDomain(), path)))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
