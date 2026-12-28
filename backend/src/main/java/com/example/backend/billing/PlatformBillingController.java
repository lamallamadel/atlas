package com.example.backend.billing;

import com.example.backend.platform.PlatformAction;
import com.example.backend.platform.PlatformAgencyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Équipe Atlas : abonnements de toutes les agences, virements reçus, accès offerts. */
@RestController
@RequestMapping("/api/v1/admin/billing")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Abonnements (plateforme)", description = "Suivi des abonnements et des virements")
public class PlatformBillingController {

    public record PaidRequest(String reference, LocalDate paidOn) {}

    public record ComplimentaryRequest(boolean complimentary) {}

    private final SubscriptionService subscriptions;
    private final InvoiceService invoices;
    private final PlatformAgencyService agencies;

    public PlatformBillingController(SubscriptionService subscriptions, InvoiceService invoices, PlatformAgencyService agencies) {
        this.subscriptions = subscriptions;
        this.invoices = invoices;
        this.agencies = agencies;
    }

    @GetMapping
    public List<SubscriptionService.PlatformRow> rows() {
        return subscriptions.platformRows();
    }

    @PostMapping("/invoices/{id}/paid")
    @Operation(summary = "Virement reçu : facture payée, période couverte")
    @PlatformAction(
            value = "INVOICE_PAID",
            org = "#result.orgId()",
            target = "#id",
            reason = "#body?.reference()")
    public SubscriptionService.PlatformRow paid(
            @PathVariable Long id, @RequestBody PaidRequest body) {
        return subscriptions.markPaid(
                id, body == null ? null : body.reference(), body == null ? null : body.paidOn());
    }

    @PutMapping("/agencies/{orgId}/complimentary")
    @PlatformAction(
            value = "SUBSCRIPTION_COMPLIMENTARY",
            org = "#orgId",
            target = "#body?.complimentary()")
    public SubscriptionService.PlatformRow complimentary(
            @PathVariable String orgId, @RequestBody ComplimentaryRequest body) {
        agencies.agency(orgId);
        return subscriptions.setComplimentary(orgId, body != null && body.complimentary());
    }

    @GetMapping("/invoices/{id}")
    public ResponseEntity<byte[]> invoice(@PathVariable Long id) {
        return BillingController.html(invoices.html(subscriptions.invoice(null, id)));
    }
}
