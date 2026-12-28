package com.example.backend.messagequota;

import com.example.backend.platform.PlatformAction;
import com.example.backend.platform.PlatformAgencyService;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Messages inclus : l'agence lit son compteur ; l'équipe Atlas pose le mode et ajoute les packs.
 */
@RestController
@Tag(name = "Messages inclus", description = "Quota mensuel des messages WhatsApp et SMS")
public class MessageQuotaController {

    public record ModeRequest(MessageBillingMode whatsapp, MessageBillingMode sms) {}

    public record PackRequest(Integer count) {}

    private final MessageQuotaService quota;
    private final PlatformAgencyService agencies;

    public MessageQuotaController(MessageQuotaService quota, PlatformAgencyService agencies) {
        this.quota = quota;
        this.agencies = agencies;
    }

    @GetMapping("/api/v1/message-quota")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','PRO')")
    @Operation(summary = "Messages inclus ce mois : quota, packs, utilisés, restants")
    public MessageQuotaService.Status mine() {
        return quota.status(TenantContext.getOrgId());
    }

    @GetMapping("/api/v1/admin/message-quota/{orgId}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public MessageQuotaService.Status of(@PathVariable String orgId) {
        return quota.status(orgId);
    }

    @PutMapping("/api/v1/admin/message-quota/{orgId}/mode")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Compte de l'agence (hors quota) ou compte Atlas (quota du palier)")
    @PlatformAction(value = "MESSAGE_QUOTA_MODE", org = "#orgId")
    public MessageQuotaService.Status mode(
            @PathVariable String orgId, @RequestBody ModeRequest body) {
        agencies.agency(orgId);
        return quota.setModes(
                orgId, body == null ? null : body.whatsapp(), body == null ? null : body.sms());
    }

    @PostMapping("/api/v1/admin/message-quota/{orgId}/packs")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Pack payé : 500 messages de plus ce mois (paiement non branché)")
    @PlatformAction(value = "MESSAGE_QUOTA_PACK", org = "#orgId")
    public MessageQuotaService.Status packs(
            @PathVariable String orgId, @RequestBody(required = false) PackRequest body) {
        agencies.agency(orgId);
        return quota.addPacks(orgId, body == null || body.count() == null ? 1 : body.count());
    }
}
