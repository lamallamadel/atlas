package com.example.backend.branding;

import com.example.backend.mandate.AgencyDirectoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Page publique d'une agence sur le portail (lot 4), sans authentification. Adresse {@code
 * /agences/<nom>-<clé>} : seule la clé compte, le nom suit les renommages. Les annonces viennent de
 * la recherche du portail ({@code /api/v1/portal/annonces?agency=<clé>}).
 */
@RestController
@RequestMapping("/api/v1/portal/agences")
@Tag(name = "Public Portals", description = "Page publique des agences")
public class PortalAgencyController {

    /**
     * @param path adresse canonique : le portail y redirige si le nom de l'adresse a changé
     */
    public record AgencyPage(
            PublicAgency agency,
            String path,
            String description,
            List<String> languages,
            List<String> propertyTypes,
            List<String> transactions,
            List<AgencyDirectoryService.Zone> zones,
            Double rating,
            int reviews) {}

    private final AgencyBrandService brands;
    private final AgencyDirectoryService directory;

    public PortalAgencyController(AgencyBrandService brands, AgencyDirectoryService directory) {
        this.brands = brands;
        this.directory = directory;
    }

    @GetMapping("/{slugAndKey}")
    @Operation(summary = "Page publique d'une agence", description = "404 si la clé est inconnue")
    public ResponseEntity<AgencyPage> page(@PathVariable String slugAndKey) {
        return brands.byKey(AgencyBrand.keyOf(slugAndKey))
                .map(
                        b -> {
                            AgencyDirectoryService.PublicProfile p =
                                    directory.publicProfile(b.orgId());
                            return ResponseEntity.ok()
                                    .cacheControl(CacheControl.noCache())
                                    .body(
                                            new AgencyPage(
                                                    PublicAgency.from(b),
                                                    b.path(),
                                                    p.description(),
                                                    p.languages(),
                                                    p.propertyTypes(),
                                                    p.transactions(),
                                                    p.zones(),
                                                    p.rating(),
                                                    p.reviews()));
                        })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{key}/logo")
    @Operation(summary = "Logo d'une agence", description = "404 sans logo")
    public ResponseEntity<byte[]> logo(@PathVariable String key) {
        return brands.logo(AgencyBrand.keyOf(key))
                .map(
                        l ->
                                ResponseEntity.ok()
                                        .contentType(MediaType.parseMediaType(l.contentType()))
                                        // L'adresse change avec le logo (?v=) : cache long.
                                        .cacheControl(
                                                CacheControl.maxAge(java.time.Duration.ofDays(30))
                                                        .cachePublic())
                                        .header("X-Content-Type-Options", "nosniff")
                                        .body(l.bytes()))
                .orElse(ResponseEntity.notFound().build());
    }
}
