package com.example.backend.referral;

import com.example.backend.platform.PlatformAction;
import com.example.backend.util.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Back-office du parrainage (super-administrateur). Aucun paiement ne part d'ici. */
@RestController
@RequestMapping("/api/v1/admin/referral")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Parrainage (plateforme)", description = "Attributions, partenaires, versements")
public class ReferralAdminController {

    private final ReferralAdminService admin;
    private final ReferralService referrals;

    public ReferralAdminController(ReferralAdminService admin, ReferralService referrals) {
        this.admin = admin;
        this.referrals = referrals;
    }

    private String actor() {
        return CurrentUser.id().orElse("plateforme");
    }

    @GetMapping("/attributions")
    public List<ReferralAdminService.AttributionRow> attributions(
            @RequestParam(name = "statut", required = false) Referral.AttributionStatus status) {
        referrals.requireEnabled();
        return admin.attributions(status);
    }

    @GetMapping("/demo-requests")
    @Operation(summary = "Demandes de démo, pour rattacher une déclaration")
    public List<ReferralAttributionService.DemoRequest> demoRequests(
            @RequestParam(name = "q", required = false) String q) {
        referrals.requireEnabled();
        return admin.demoRequests(q);
    }

    @PostMapping("/attributions")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Déclaration ou réclamation (preuve obligatoire)")
    @PlatformAction("REFERRAL_DECLARED")
    public ReferralAdminService.AttributionRow declare(
            @RequestBody ReferralAdminService.Declaration body) {
        referrals.requireEnabled();
        return admin.declare(body, actor());
    }

    @PostMapping("/attributions/{id}/agency")
    @Operation(summary = "Rattacher l'agence filleule créée")
    @PlatformAction(value = "REFERRAL_LINKED", target = "#id")
    public ReferralAdminService.AttributionRow link(
            @PathVariable Long id, @RequestBody ReferralAdminService.LinkRequest body) {
        referrals.requireEnabled();
        return admin.linkAgency(id, body);
    }

    @PostMapping("/attributions/{id}/validate")
    @Operation(summary = "Valider : mois offert ou prime acquise")
    @PlatformAction(value = "REFERRAL_VALIDATED", target = "#id")
    public ReferralAdminService.AttributionRow validate(@PathVariable Long id) {
        referrals.requireEnabled();
        return admin.validate(id, actor());
    }

    @PostMapping("/attributions/{id}/reject")
    @Operation(summary = "Rejeter (motif obligatoire)")
    @PlatformAction(value = "REFERRAL_REJECTED", target = "#id", reason = "#body?.motif()")
    public ReferralAdminService.AttributionRow reject(
            @PathVariable Long id, @RequestBody ReferralAdminService.ReasonRequest body) {
        referrals.requireEnabled();
        return admin.reject(id, body, actor());
    }

    @GetMapping("/partners")
    public List<ReferralAdminService.PartnerRow> partners(
            @RequestParam(name = "type", required = false) Referral.PartnerType type) {
        referrals.requireEnabled();
        return admin.partners(type);
    }

    @PostMapping("/partners")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Saisir un partenaire rencontré hors du site (candidat)")
    @PlatformAction("PARTNER_CREATED")
    public ReferralAdminService.PartnerRow createPartner(
            @RequestBody ReferralAdminService.PartnerCreate body) {
        referrals.requireEnabled();
        return admin.createPartner(body);
    }

    @PatchMapping("/partners/{id}")
    @Operation(summary = "Accepter, refuser, suspendre, réactiver ou clore")
    @PlatformAction(value = "PARTNER_UPDATED", target = "#id")
    public ReferralAdminService.PartnerRow updatePartner(
            @PathVariable Long id, @RequestBody ReferralAdminService.PartnerUpdate body) {
        referrals.requireEnabled();
        return admin.updatePartner(id, body);
    }

    @GetMapping("/rewards")
    public List<ReferralAdminService.RewardRow> rewards(
            @RequestParam(name = "type", required = false) Referral.RewardType type) {
        referrals.requireEnabled();
        return admin.rewards(type);
    }

    @PostMapping("/rewards/{id}/reclaim")
    @Operation(summary = "Reprendre une récompense (motif obligatoire)")
    @PlatformAction(value = "REWARD_RECLAIMED", target = "#id", reason = "#body?.motif()")
    public ReferralAdminService.RewardRow reclaim(
            @PathVariable Long id, @RequestBody ReferralAdminService.ReasonRequest body) {
        referrals.requireEnabled();
        return admin.reclaim(id, body);
    }

    @GetMapping("/payouts")
    public List<ReferralAdminService.PayoutRow> payouts(
            @RequestParam(name = "trimestre", required = false) String quarter) {
        referrals.requireEnabled();
        return admin.payouts(quarter);
    }

    @PostMapping("/payouts")
    @Operation(summary = "Préparer les versements du trimestre (aucun virement n'est fait)")
    @PlatformAction("PAYOUTS_PREPARED")
    public ReferralAdminService.PayoutRun prepare(
            @RequestBody ReferralAdminService.PayoutRequest body) {
        referrals.requireEnabled();
        return admin.preparePayouts(body);
    }

    @PostMapping("/payouts/{id}/paid")
    @Operation(summary = "Virement fait à la main : référence et date obligatoires")
    @PlatformAction(value = "PAYOUT_PAID", target = "#id")
    public ReferralAdminService.PayoutRow paid(
            @PathVariable Long id, @RequestBody ReferralAdminService.PaidRequest body) {
        referrals.requireEnabled();
        return admin.markPaid(id, body);
    }

    @GetMapping("/payouts/export")
    @Operation(summary = "Export comptable du trimestre (CSV)")
    public ResponseEntity<byte[]> export(@RequestParam(name = "trimestre") String quarter) {
        referrals.requireEnabled();
        String q = ReferralAdminService.normalizeQuarter(quarter);
        byte[] body = ("﻿" + admin.exportCsv(q)).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"versements-parrainage-" + q + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(body);
    }

    @GetMapping("/rules")
    public List<ReferralSettings.Rule> rules() {
        referrals.requireEnabled();
        return admin.rules();
    }
}
