package com.example.backend.accounting;

import com.example.backend.accounting.AccountingReviewDtos.HandledRequest;
import com.example.backend.accounting.AccountingReviewDtos.LinkRequest;
import com.example.backend.accounting.AccountingReviewDtos.OperationView;
import com.example.backend.accounting.AccountingReviewDtos.ReasonRequest;
import com.example.backend.accounting.AccountingReviewDtos.ReviewView;
import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** « Comptabilité à traiter » (SF-25, lot 2.4) : administrateur et comptable. */
@RestController
@RequestMapping("/api/v1/accounting")
@RequiresFeature(Feature.ADDON_INTEGRATIONS)
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
public class AccountingReviewController {

    private final AccountingReviewService review;

    public AccountingReviewController(AccountingReviewService review) {
        this.review = review;
    }

    @GetMapping("/review")
    public ReviewView list() {
        return review.list();
    }

    @PostMapping("/review/{id}/retry")
    public OperationView retry(@PathVariable Long id) {
        return review.retry(id);
    }

    @PostMapping("/review/{id}/link")
    public OperationView link(@PathVariable Long id, @RequestBody LinkRequest in) {
        return review.link(id, in == null ? null : in.remoteId());
    }

    @PostMapping("/review/{id}/handled")
    public OperationView handled(@PathVariable Long id, @RequestBody HandledRequest in) {
        return review.handled(
                id, in == null ? null : in.legalNumber(), in == null ? null : in.note());
    }

    @PostMapping("/review/{id}/cancel")
    public OperationView cancel(@PathVariable Long id, @RequestBody ReasonRequest in) {
        return review.cancel(id, in == null ? null : in.reason());
    }

    @PostMapping("/findings/{id}/resolve")
    public ResponseEntity<Void> resolve(@PathVariable Long id, @RequestBody ReasonRequest in) {
        review.resolveFinding(id, in == null ? null : in.reason());
        return ResponseEntity.noContent().build();
    }
}
