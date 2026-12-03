package com.example.backend.integrations;

import com.example.backend.integrations.FeedPublicationService.FeedContent;
import com.example.backend.integrations.IntegrationFeedEntity.Kind;
import com.example.backend.integrations.IntegrationsService.IntegrationsView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Locale;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Paramètres → Intégrations (`/api/v1/integrations`) et adresses privées lues par les portails et
 * les calendriers (`/api/v1/portal/feeds/{jeton}.xml|.ics`, sans connexion : le jeton est le
 * secret).
 */
@RestController
@Tag(name = "Integrations", description = "WhatsApp, diffusion Mubawab et Avito, agenda iCal")
public class IntegrationsController {

    private final IntegrationsService integrations;
    private final FeedPublicationService publication;

    public IntegrationsController(
            IntegrationsService integrations, FeedPublicationService publication) {
        this.integrations = integrations;
        this.publication = publication;
    }

    @GetMapping("/api/v1/integrations")
    @PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN')")
    @Operation(summary = "État réel de chaque intégration de l'agence et de l'utilisateur")
    public IntegrationsView status() {
        return integrations.status();
    }

    @PostMapping("/api/v1/integrations/{kind}/feed")
    @PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN')")
    @Operation(summary = "Créer ou remplacer l'adresse privée (mubawab, avito, ical)")
    public IntegrationsView renew(@PathVariable String kind) {
        return integrations.renew(kind(kind));
    }

    @DeleteMapping("/api/v1/integrations/{kind}/feed")
    @PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN')")
    @Operation(summary = "Couper l'adresse privée")
    public IntegrationsView disable(@PathVariable String kind) {
        return integrations.disable(kind(kind));
    }

    @GetMapping("/api/v1/portal/feeds/{token}.xml")
    @Operation(summary = "Flux XML des annonces publiées, lu par Mubawab ou Avito")
    public ResponseEntity<String> listingsFeed(@PathVariable String token) {
        return serve(token, false);
    }

    @GetMapping("/api/v1/portal/feeds/{token}.ics")
    @Operation(summary = "Agenda iCal des rendez-vous d'un membre")
    public ResponseEntity<String> calendarFeed(@PathVariable String token) {
        return serve(token, true);
    }

    private ResponseEntity<String> serve(String token, boolean ical) {
        FeedContent content =
                publication
                        .read(token, ical)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.contentType()))
                .cacheControl(CacheControl.noStore())
                .header("Content-Disposition", "inline; filename=\"" + content.fileName() + "\"")
                .header("X-Robots-Tag", "noindex")
                .body(content.body());
    }

    private static Kind kind(String value) {
        try {
            return Kind.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Intégration inconnue");
        }
    }
}
