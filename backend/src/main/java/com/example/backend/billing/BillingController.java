package com.example.backend.billing;

import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Abonnement de l'agence courante : état (tous les membres, pour le bandeau), écran Abonnement
 * (administrateur et managers), choix de l'offre et résiliation (administrateur), factures.
 */
@RestController
@RequestMapping("/api/v1/billing")
@Tag(name = "Abonnement", description = "Offre, paiement et factures de l'agence")
public class BillingController {

    private final SubscriptionService subscriptions;
    private final InvoiceService invoices;

    public BillingController(SubscriptionService subscriptions, InvoiceService invoices) {
        this.subscriptions = subscriptions;
        this.invoices = invoices;
    }

    @GetMapping("/status")
    @PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','ACCOUNTANT')")
    @Operation(summary = "État de l'abonnement (bandeau)")
    public SubscriptionService.StatusView status() {
        return subscriptions.status(TenantContext.getOrgId());
    }

    @GetMapping("/subscription")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    @Operation(summary = "Écran Abonnement")
    public SubscriptionService.View subscription() {
        return subscriptions.view(TenantContext.getOrgId());
    }

    @PostMapping("/subscription")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Choisir une offre (virement : facture émise ; carte : page Stripe)")
    public SubscriptionService.ChoiceResult choose(@RequestBody SubscriptionService.Choice choice) {
        return subscriptions.choose(TenantContext.getOrgId(), choice);
    }

    @PostMapping("/subscription/cancel")
    @PreAuthorize("hasRole('ADMIN')")
    public SubscriptionService.View cancel() {
        return subscriptions.cancel(TenantContext.getOrgId());
    }

    @PostMapping("/subscription/resume")
    @PreAuthorize("hasRole('ADMIN')")
    public SubscriptionService.View resume() {
        return subscriptions.resume(TenantContext.getOrgId());
    }

    @GetMapping("/invoices")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public List<SubscriptionService.InvoiceRow> invoices() {
        return subscriptions.invoiceRows(TenantContext.getOrgId());
    }

    @GetMapping("/invoices/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    @Operation(summary = "Facture imprimable (HTML autonome)")
    public ResponseEntity<byte[]> invoice(@PathVariable Long id) {
        return html(invoices.html(subscriptions.invoice(TenantContext.getOrgId(), id)));
    }

    static ResponseEntity<byte[]> html(String html) {
        return ResponseEntity.ok()
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noStore())
                .body(html.getBytes(StandardCharsets.UTF_8));
    }
}
