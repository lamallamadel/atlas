package com.example.backend.accounting;

import com.example.backend.accounting.FeeRequestDtos.CreditNoteRequest;
import com.example.backend.accounting.FeeRequestDtos.FeeRequestView;
import com.example.backend.accounting.FeeRequestDtos.ManagementRequest;
import com.example.backend.accounting.FeeRequestDtos.PartyInput;
import com.example.backend.accounting.FeeRequestDtos.PartyView;
import com.example.backend.accounting.FeeRequestDtos.PaymentRequest;
import com.example.backend.accounting.FeeRequestDtos.PrepareRequest;
import com.example.backend.accounting.FeeRequestDtos.ReasonRequest;
import com.example.backend.accounting.FeeRequestDtos.UpdateRequest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Facturation des honoraires de l'agence (SF-25 § 8), ouverte par l'option {@code
 * addon.integrations} (EX-CPT-021). Préparer et compléter : membres de l'agence (un agent, ses
 * dossiers) et comptable ; valider, émettre un avoir et saisir un règlement : administrateur et
 * comptable (SF-25 § 7, décidé par {@code AccessPolicy}).
 */
@RestController
@RequiresFeature(Feature.ADDON_INTEGRATIONS)
@PreAuthorize("hasAnyRole('ADMIN','PRO','ACCOUNTANT')")
public class FeeRequestController {

    private final FeeRequestService requests;
    private final CreditNoteService creditNotes;
    private final FeePaymentService payments;
    private final BillingPartyService parties;

    public FeeRequestController(
            FeeRequestService requests,
            CreditNoteService creditNotes,
            FeePaymentService payments,
            BillingPartyService parties) {
        this.requests = requests;
        this.creditNotes = creditNotes;
        this.payments = payments;
        this.parties = parties;
    }

    @GetMapping("/api/v1/dossiers/{dossierId}/fee-requests")
    public List<FeeRequestView> forDossier(@PathVariable Long dossierId) {
        return requests.forDossier(dossierId);
    }

    @PostMapping("/api/v1/dossiers/{dossierId}/fee-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public List<FeeRequestView> prepare(
            @PathVariable Long dossierId, @RequestBody(required = false) PrepareRequest body) {
        return requests.prepare(dossierId, body);
    }

    /** Honoraires de gestion d'un compte, sans dossier. */
    @GetMapping("/api/v1/accounts/{accountId}/fee-requests")
    public List<FeeRequestView> forAccount(@PathVariable Long accountId) {
        return requests.forAccount(accountId);
    }

    @PostMapping("/api/v1/accounts/{accountId}/fee-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public FeeRequestView prepareForAccount(
            @PathVariable Long accountId, @RequestBody ManagementRequest body) {
        return requests.prepareForAccount(accountId, body);
    }

    @GetMapping("/api/v1/fee-requests")
    public List<FeeRequestView> list(@RequestParam("status") List<FeeRequestStatus> statuses) {
        return requests.list(statuses);
    }

    @GetMapping("/api/v1/fee-requests/{id}")
    public FeeRequestView get(@PathVariable Long id) {
        return requests.get(id);
    }

    @PutMapping("/api/v1/fee-requests/{id}")
    public FeeRequestView update(@PathVariable Long id, @RequestBody UpdateRequest body) {
        return requests.update(id, body);
    }

    @PostMapping("/api/v1/fee-requests/{id}/validate")
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
    public FeeRequestView validate(@PathVariable Long id) {
        return requests.validate(id);
    }

    @PostMapping("/api/v1/fee-requests/{id}/cancel")
    public FeeRequestView cancel(@PathVariable Long id, @RequestBody ReasonRequest body) {
        return requests.cancel(id, body == null ? null : body.reason());
    }

    @PostMapping("/api/v1/fee-requests/{id}/credit-notes")
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
    @ResponseStatus(HttpStatus.CREATED)
    public FeeRequestView creditNote(@PathVariable Long id, @RequestBody CreditNoteRequest body) {
        return creditNotes.create(id, body);
    }

    @PostMapping("/api/v1/fee-requests/{id}/payments")
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
    @ResponseStatus(HttpStatus.CREATED)
    public FeeRequestView recordPayment(@PathVariable Long id, @RequestBody PaymentRequest body) {
        return payments.record(id, body);
    }

    @PostMapping("/api/v1/fee-payments/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
    public FeeRequestView cancelPayment(@PathVariable Long id, @RequestBody ReasonRequest body) {
        return payments.cancel(id, body == null ? null : body.reason());
    }

    @GetMapping("/api/v1/accounting/billing-parties")
    public List<PartyView> searchParties(@RequestParam(required = false) String q) {
        return parties.search(q);
    }

    @PostMapping("/api/v1/accounting/billing-parties")
    @ResponseStatus(HttpStatus.CREATED)
    public PartyView createParty(@RequestBody PartyInput body) {
        return parties.create(body);
    }

    @PutMapping("/api/v1/accounting/billing-parties/{id}")
    public PartyView updateParty(@PathVariable Long id, @RequestBody PartyInput body) {
        return parties.update(id, body);
    }
}
