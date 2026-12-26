package com.example.backend.deals;

import com.example.backend.deals.CampaignService.CampaignRequest;
import com.example.backend.deals.CampaignService.CampaignView;
import com.example.backend.deals.PeopleService.ContactView;
import com.example.backend.deals.PeopleService.PageView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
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
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(q, page, size);
    }

    @GetMapping("/{id}")
    public CampaignView get(@PathVariable Long id) {
        return service.get(id);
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
    public PageView<ContactView> contacts(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.contacts(id, page, size);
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
