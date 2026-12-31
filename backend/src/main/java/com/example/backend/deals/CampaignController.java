package com.example.backend.deals;

import com.example.backend.deals.CampaignService.CampaignRequest;
import com.example.backend.deals.CampaignService.CampaignView;
import com.example.backend.deals.CampaignService.ChannelRow;
import com.example.backend.deals.CampaignService.ConsentSummary;
import com.example.backend.deals.CampaignService.EnrolledView;
import com.example.backend.deals.CampaignService.LeadFilter;
import com.example.backend.deals.CampaignService.Leads;
import com.example.backend.deals.CampaignService.Overview;
import com.example.backend.deals.CampaignService.SendView;
import com.example.backend.deals.CampaignService.Summary;
import com.example.backend.deals.PeopleService.PageView;
import com.example.backend.people.CampaignChannel;
import com.example.backend.people.CampaignState;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Campagnes de l'agence et contacts inscrits (ADR 0015). */
@RestController
@RequestMapping("/api/v1/campaigns")
@PreAuthorize("hasAnyRole('ADMIN','PRO')")
public class CampaignController {

    /**
     * @param expected destinataires annoncés à l'écran
     */
    public record MessageRequest(@NotNull String language, @NotNull Integer expected) {}

    private final CampaignService service;
    private final CampaignMessageService messages;

    public CampaignController(CampaignService service, CampaignMessageService messages) {
        this.service = service;
        this.messages = messages;
    }

    @GetMapping
    public PageView<CampaignView> list(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) CampaignState state,
            @RequestParam(required = false) CampaignChannel channel,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(q, state, channel, page, size);
    }

    /** Chiffres clés de l'agence, décompte par état et limite du niveau. */
    @GetMapping("/summary")
    public Summary summary(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) CampaignChannel channel) {
        return service.summary(q, channel);
    }

    /** Ce que chaque canal a rapporté. */
    @GetMapping("/channels")
    public List<ChannelRow> channels() {
        return service.channels();
    }

    /** Contacts qu'on peut inscrire ; {@code campaignId} écarte ceux qui le sont déjà. */
    @GetMapping("/candidates")
    public PageView<EnrolledView> candidates(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) Long campaignId,
            @RequestParam(defaultValue = "10") int size) {
        return service.candidates(q, campaignId, size);
    }

    @GetMapping("/{id}")
    public CampaignView get(@PathVariable Long id) {
        return service.get(id);
    }

    @GetMapping("/{id}/overview")
    public Overview overview(@PathVariable Long id) {
        return service.overview(id);
    }

    @GetMapping("/{id}/leads")
    public Leads leads(
            @PathVariable Long id,
            @RequestParam(defaultValue = "ALL") LeadFilter filter,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.leads(id, filter, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CampaignView create(@Valid @RequestBody CampaignRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id}")
    public CampaignView update(@PathVariable Long id, @Valid @RequestBody CampaignRequest request) {
        return service.update(id, request);
    }

    @GetMapping("/{id}/contacts")
    public PageView<EnrolledView> contacts(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.contacts(id, page, size);
    }

    /** Part des inscrits qui ont confirmé leur accord pour recevoir des propositions. */
    @GetMapping("/{id}/contacts/consents")
    public ConsentSummary consents(@PathVariable Long id) {
        return service.consents(id);
    }

    @PutMapping("/{id}/contacts/{contactId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addContact(@PathVariable Long id, @PathVariable Long contactId) {
        service.addContact(id, contactId);
    }

    @GetMapping("/{id}/messages/audience")
    public CampaignMessageService.Audience audience(
            @PathVariable Long id, @RequestParam(defaultValue = "fr") String language) {
        return messages.audience(id, language);
    }

    /** Relances déjà envoyées, la plus récente d'abord. */
    @GetMapping("/{id}/messages/sends")
    public List<SendView> sends(@PathVariable Long id) {
        return messages.sends(id);
    }

    @PostMapping("/{id}/messages")
    public CampaignMessageService.SendResult send(
            @PathVariable Long id, @Valid @RequestBody MessageRequest request) {
        return messages.send(id, request.language(), request.expected());
    }

    @DeleteMapping("/{id}/contacts/{contactId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeContact(@PathVariable Long id, @PathVariable Long contactId) {
        service.removeContact(id, contactId);
    }
}
