package com.example.backend.deals;

import com.example.backend.deals.PeopleService.AccountView;
import com.example.backend.deals.PeopleService.ContactPatch;
import com.example.backend.deals.PeopleService.ContactSheet;
import com.example.backend.deals.PeopleService.ContactView;
import com.example.backend.deals.PeopleService.CustomerView;
import com.example.backend.deals.PeopleService.DealView;
import com.example.backend.deals.PeopleService.PageView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Contacts, clients et comptes de l'agence (ADR 0015). */
@RestController
@PreAuthorize("hasAnyRole('ADMIN','PRO','SUPER_ADMIN')")
public class PeopleController {

    public record ContactChoice(@NotNull Long contactId) {}

    /** Valeur absente : aucune campagne, aucune société. */
    public record CampaignChoice(Long campaignId) {}

    public record CompanyChoice(Long companyId) {}

    public record AccountStatusChange(
            @NotNull AccountEntity.Status status, @Size(max = 500) String reason) {}

    private final PeopleService people;

    public PeopleController(PeopleService people) {
        this.people = people;
    }

    @GetMapping("/api/v1/contacts")
    public PageView<ContactView> contacts(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return people.contacts(q, page, size);
    }

    @GetMapping("/api/v1/contacts/{id}")
    public ContactSheet contact(@PathVariable Long id) {
        return people.contact(id);
    }

    @PatchMapping("/api/v1/contacts/{id}")
    public ContactView update(@PathVariable Long id, @Valid @RequestBody ContactPatch patch) {
        return people.update(id, patch);
    }

    @GetMapping("/api/v1/leads")
    public PageView<PeopleService.LeadView> leads(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return people.leads(q, page, size);
    }

    @GetMapping("/api/v1/opportunities")
    public PageView<PeopleService.OpportunityView> opportunities(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) OpportunityEntity.Kind kind,
            @RequestParam(defaultValue = "OPEN") PeopleService.DealState state,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return people.deals(q, kind, state, page, size);
    }

    @GetMapping("/api/v1/customers")
    public PageView<CustomerView> customers(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return people.customers(q, page, size);
    }

    @PostMapping("/api/v1/accounts/{id}/status")
    public AccountView status(
            @PathVariable Long id, @Valid @RequestBody AccountStatusChange change) {
        return people.changeStatus(id, change.status(), change.reason());
    }

    @GetMapping("/api/v1/dossiers/{id}/deal")
    public DealView deal(@PathVariable Long id) {
        return people.deal(id);
    }

    @PutMapping("/api/v1/dossiers/{id}/deal/contact")
    public DealView chooseContact(@PathVariable Long id, @Valid @RequestBody ContactChoice choice) {
        return people.chooseContact(id, choice.contactId());
    }

    @PutMapping("/api/v1/dossiers/{id}/deal/campaign")
    public DealView chooseCampaign(@PathVariable Long id, @RequestBody CampaignChoice choice) {
        return people.chooseCampaign(id, choice.campaignId());
    }

    @PutMapping("/api/v1/contacts/{id}/company")
    public ContactSheet chooseCompany(@PathVariable Long id, @RequestBody CompanyChoice choice) {
        return people.chooseCompany(id, choice.companyId());
    }
}
