package com.example.backend.platform;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin/agencies")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Agences (plateforme)", description = "Création complète et fiche d'une agence")
public class PlatformAgencyController {

    private final AgencyCreationService creation;
    private final PlatformAgencyService agencies;
    private final AgencyAdminDirectory directory;
    private final DemoAgencyService demos;

    public PlatformAgencyController(
            AgencyCreationService creation,
            PlatformAgencyService agencies,
            AgencyAdminDirectory directory,
            DemoAgencyService demos) {
        this.creation = creation;
        this.agencies = agencies;
        this.directory = directory;
        this.demos = demos;
    }

    @GetMapping("/from-demo/{dossierId}")
    @Operation(
            summary =
                    "Fiche proposée pour l'agence d'une demande de démo, et l'agence déjà créée"
                            + " s'il y en a une (SF-04)")
    public DemoAgencyService.Draft fromDemo(@PathVariable Long dossierId) {
        return demos.draft(dossierId);
    }

    @PostMapping
    @Operation(summary = "Créer une agence, son essai et le compte de son administrateur")
    @PlatformAction(
            value = "AGENCY_CREATED",
            org = "#result.orgId()",
            target =
                    "#body.requestId() != null ? 'demande ' + #body.requestId() :"
                            + " (#body.demoDossierId() != null ? 'démo ' + #body.demoDossierId() :"
                            + " null)")
    public ResponseEntity<AgencyCreationService.Created> create(
            @RequestBody AgencyCreationService.CreateRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(creation.create(body));
    }

    @GetMapping("/{orgId}")
    @Operation(summary = "Fiche d'une agence")
    public PlatformAgencyService.Sheet sheet(@PathVariable String orgId) {
        return agencies.sheet(orgId);
    }

    public record RequestLimitBody(Integer requestsPerMinute) {}

    @PutMapping("/{orgId}/request-limit")
    @Operation(summary = "Requêtes par minute de l'agence ; vide : limite standard")
    @PlatformAction(
            value = "REQUEST_LIMIT_CHANGED",
            org = "#orgId",
            target = "#body.requestsPerMinute() ?: 'standard'")
    public PlatformAgencyService.Sheet requestLimit(
            @PathVariable String orgId, @RequestBody RequestLimitBody body) {
        agencies.setRequestLimit(orgId, body.requestsPerMinute());
        return agencies.sheet(orgId);
    }

    @PostMapping("/{orgId}/members/{userId}/invitation")
    @Operation(summary = "Renvoyer l'e-mail d'invitation d'un membre")
    @PlatformAction(value = "INVITATION_SENT", org = "#orgId", target = "#userId")
    public Map<String, Boolean> invite(@PathVariable String orgId, @PathVariable String userId) {
        agencies.agency(orgId);
        if (!directory.sendInvitation(orgId, userId)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "INVITATION_FAILED: l'e-mail n'est pas parti. Vérifiez l'envoi d'e-mails de"
                            + " l'annuaire, puis recommencez.");
        }
        return Map.of("invitationSent", true);
    }
}
