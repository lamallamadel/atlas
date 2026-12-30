package com.example.backend.deals;

import com.example.backend.deals.PeopleService.ContactView;
import com.example.backend.deals.PeopleService.PageView;
import com.example.backend.people.CampaignChannel;
import com.example.backend.people.CampaignContactEntity;
import com.example.backend.people.CampaignContactRepository;
import com.example.backend.people.CampaignEntity;
import com.example.backend.people.CampaignGoalMetric;
import com.example.backend.people.CampaignRepository;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.security.AccessPolicy;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Campagnes de l'agence (ADR 0015) : d'où viennent des leads, et quels contacts y sont inscrits.
 * Les managers les créent ; les chiffres sont comptés sur les dossiers que la personne peut voir.
 * Les messages partent de {@link CampaignMessageService}.
 */
@Service
public class CampaignService {

    /**
     * @param channel canal par lequel la campagne est menée, facultatif
     * @param goalMetric chiffre visé par l'objectif ; va avec {@code goalTarget}, ou reste vide
     * @param goalTarget nombre à atteindre, à partir de 1
     */
    public record CampaignRequest(
            @NotBlank @Size(max = 255) String name,
            LocalDate startsOn,
            LocalDate endsOn,
            CampaignChannel channel,
            CampaignGoalMetric goalMetric,
            @Min(1) Integer goalTarget) {}

    public record CampaignView(
            Long id,
            String name,
            LocalDate startsOn,
            LocalDate endsOn,
            CampaignChannel channel,
            CampaignGoalMetric goalMetric,
            Integer goalTarget,
            long leads,
            long qualified,
            long won) {}

    private final CampaignRepository campaigns;
    private final CampaignContactRepository members;
    private final ContactRepository contacts;

    public CampaignService(
            CampaignRepository campaigns,
            CampaignContactRepository members,
            ContactRepository contacts) {
        this.campaigns = campaigns;
        this.members = members;
        this.contacts = contacts;
    }

    @Transactional(readOnly = true)
    public PageView<CampaignView> list(String q, int page, int size) {
        Page<CampaignEntity> found =
                campaigns.search(
                        PeopleService.org(),
                        PeopleService.like(q),
                        PeopleService.page(page, size).withSort(Sort.unsorted()));
        return PeopleService.view(found, views(found.getContent()));
    }

    @Transactional(readOnly = true)
    public CampaignView get(Long id) {
        return views(List.of(require(id))).get(0);
    }

    @Transactional
    public CampaignView create(CampaignRequest request) {
        requireManager();
        CampaignEntity c = new CampaignEntity();
        c.setOrgId(PeopleService.org());
        return save(c, request);
    }

    @Transactional
    public CampaignView update(Long id, CampaignRequest request) {
        requireManager();
        return save(require(id), request);
    }

    @Transactional(readOnly = true)
    public PageView<ContactView> contacts(Long id, int page, int size) {
        require(id);
        Page<ContactEntity> found =
                contacts.findOfCampaign(PeopleService.org(), id, PeopleService.page(page, size));
        return PeopleService.view(found, found.map(ContactView::of).getContent());
    }

    /** Inscrire deux fois le même contact ne change rien. */
    @Transactional
    public void addContact(Long id, Long contactId) {
        require(id);
        ContactEntity contact = requireContact(contactId);
        if (contact.isConfidential()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Un propriétaire confidentiel ne s'inscrit pas dans une campagne.");
        }
        if (members.findByCampaignIdAndContactId(id, contactId).isEmpty()) {
            CampaignContactEntity link = new CampaignContactEntity();
            link.setOrgId(PeopleService.org());
            link.setCampaignId(id);
            link.setContactId(contactId);
            members.save(link);
        }
    }

    @Transactional
    public void removeContact(Long id, Long contactId) {
        require(id);
        requireContact(contactId);
        members.findByCampaignIdAndContactId(id, contactId).ifPresent(members::delete);
    }

    CampaignEntity require(Long id) {
        return campaigns
                .findById(id)
                .filter(c -> PeopleService.org().equals(c.getOrgId()))
                .orElseThrow(() -> new EntityNotFoundException("Campagne introuvable"));
    }

    private CampaignView save(CampaignEntity c, CampaignRequest request) {
        if (request.startsOn() != null
                && request.endsOn() != null
                && request.endsOn().isBefore(request.startsOn())) {
            throw new IllegalArgumentException("La fin précède le début de la campagne.");
        }
        if (request.goalMetric() == null && request.goalTarget() != null) {
            throw new IllegalArgumentException("Choisissez le chiffre visé par l'objectif.");
        }
        if (request.goalMetric() != null && request.goalTarget() == null) {
            throw new IllegalArgumentException("Indiquez le nombre à atteindre, à partir de 1.");
        }
        c.setName(request.name().strip());
        c.setStartsOn(request.startsOn());
        c.setEndsOn(request.endsOn());
        c.setChannel(request.channel());
        c.setGoal(request.goalMetric(), request.goalTarget());
        return views(List.of(campaigns.saveAndFlush(c))).get(0);
    }

    private List<CampaignView> views(List<CampaignEntity> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Map<Long, CampaignRepository.Figures> figures =
                campaigns
                        .figures(
                                PeopleService.org(),
                                list.stream().map(CampaignEntity::getId).toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        CampaignRepository.Figures::getCampaignId,
                                        Function.identity()));
        return list.stream()
                .map(
                        c -> {
                            CampaignRepository.Figures f = figures.get(c.getId());
                            return new CampaignView(
                                    c.getId(),
                                    c.getName(),
                                    c.getStartsOn(),
                                    c.getEndsOn(),
                                    c.getChannel(),
                                    c.getGoalMetric(),
                                    c.getGoalTarget(),
                                    f == null ? 0 : f.getLeads(),
                                    f == null ? 0 : f.getQualified(),
                                    f == null ? 0 : f.getWon());
                        })
                .toList();
    }

    private ContactEntity requireContact(Long id) {
        return contacts.findById(id)
                .filter(
                        c ->
                                PeopleService.org().equals(c.getOrgId())
                                        && c.getArchivedAt() == null
                                        && PeopleService.seen(c))
                .orElseThrow(() -> new EntityNotFoundException("Contact introuvable"));
    }

    static void requireManager() {
        if (!AccessPolicy.isManagerOrAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Seuls les managers et l'administrateur gèrent les campagnes.");
        }
    }
}
