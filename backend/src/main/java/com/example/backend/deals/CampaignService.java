package com.example.backend.deals;

import com.example.backend.billing.AgencyPlan;
import com.example.backend.billing.Plan;
import com.example.backend.billing.PlanLimits;
import com.example.backend.deals.PeopleService.PageView;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.people.CampaignChannel;
import com.example.backend.people.CampaignContactEntity;
import com.example.backend.people.CampaignContactRepository;
import com.example.backend.people.CampaignEntity;
import com.example.backend.people.CampaignGoalMetric;
import com.example.backend.people.CampaignRepository;
import com.example.backend.people.CampaignSendEntity;
import com.example.backend.people.CampaignSendRepository;
import com.example.backend.people.CampaignState;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.security.AccessPolicy;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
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

    private static final int MAX_CONTACTS = CampaignMessageService.MAX_CONTACTS;
    private static final int LATEST_LEADS = 5;
    private static final int MAX_CANDIDATES = 20;

    /**
     * @param channel canal par lequel la campagne est menée, facultatif
     * @param goalMetric chiffre visé par l'objectif ; va avec {@code goalTarget}, ou reste vide
     * @param goalTarget nombre à atteindre, à partir de 1
     * @param budget budget prévu, en dirhams entiers
     * @param contactIds contacts à inscrire dès la création ; ignoré à la modification
     */
    public record CampaignRequest(
            @NotBlank @Size(max = 255) String name,
            LocalDate startsOn,
            LocalDate endsOn,
            CampaignChannel channel,
            CampaignGoalMetric goalMetric,
            @Min(1) Integer goalTarget,
            @Min(1) Integer budget,
            @Size(max = 500) List<@NotNull Long> contactIds) {}

    /**
     * @param budget vide pour qui n'est ni manager ni administrateur
     */
    public record CampaignView(
            Long id,
            String name,
            LocalDate startsOn,
            LocalDate endsOn,
            CampaignState state,
            CampaignChannel channel,
            CampaignGoalMetric goalMetric,
            Integer goalTarget,
            Integer budget,
            long leads,
            long qualified,
            long won) {}

    /**
     * Limite du niveau de l'agence sur les campagnes en cours ou à venir.
     *
     * @param max {@code -1} : sans limite
     * @param message ce qu'on dit à l'agence quand la limite est atteinte, sinon vide
     */
    public record Limit(int max, long open, boolean reached, String message) {}

    /**
     * Chiffres clés de toutes les campagnes, puis décompte par état de celles qui répondent à la
     * recherche et au canal choisis.
     *
     * @param channels canaux qu'au moins une campagne utilise
     */
    public record Summary(
            long campaigns,
            long active,
            long leads,
            long qualified,
            long won,
            long matching,
            long matchingActive,
            long matchingUpcoming,
            long matchingEnded,
            List<CampaignChannel> channels,
            Limit limit) {}

    /**
     * @param channel vide : campagnes créées avant qu'on leur demande un canal
     * @param budget budget des campagnes du canal qui en ont un ; vide hors managers
     * @param paidLeads leads de ces seules campagnes, pour le coût par lead ; vide hors managers
     */
    public record ChannelRow(
            CampaignChannel channel,
            long campaigns,
            long leads,
            long qualified,
            long won,
            Long budget,
            Long paidLeads) {}

    public record StepView(String statusCode, DossierStatus status, long leads) {}

    public record AgentView(String name, long leads, long qualified, long won) {}

    public record LeadView(
            Long dossierId,
            String client,
            String caseType,
            String statusCode,
            DossierStatus status,
            boolean qualified,
            String agent,
            LocalDateTime receivedAt) {}

    public record SendView(
            LocalDateTime sentAt, String language, String by, int queued, int refused) {

        static SendView of(CampaignSendEntity s) {
            return new SendView(
                    s.getCreatedAt(),
                    s.getLanguage(),
                    s.getSentByName(),
                    s.getQueued(),
                    s.getRefused());
        }
    }

    /**
     * @param agents par agent, pour les managers ; vide sinon
     * @param lastSend dernière relance, pour les managers ; vide sinon
     * @param contacts contacts inscrits
     */
    public record Overview(
            List<StepView> steps,
            List<AgentView> agents,
            List<LeadView> latest,
            long contacts,
            SendView lastSend) {}

    public enum LeadFilter {
        ALL,
        QUALIFIED,
        WON,
        LOST
    }

    public record Leads(PageView<LeadView> page, long all, long qualified, long won, long lost) {}

    /** Contact inscrit ou à inscrire, avec son accord pour recevoir des propositions. */
    public record EnrolledView(
            Long id, String displayName, String phone, String email, boolean consentConfirmed) {}

    /**
     * @param confirmed vide au-delà de 500 inscrits : on ne les passe pas tous en revue
     */
    public record ConsentSummary(long total, Long confirmed) {}

    private final CampaignRepository campaigns;
    private final CampaignContactRepository members;
    private final ContactRepository contacts;
    private final CampaignSendRepository sends;
    private final CampaignConsents consents;
    private final AgencyPlan agencyPlan;

    public CampaignService(
            CampaignRepository campaigns,
            CampaignContactRepository members,
            ContactRepository contacts,
            CampaignSendRepository sends,
            CampaignConsents consents,
            AgencyPlan agencyPlan) {
        this.campaigns = campaigns;
        this.members = members;
        this.contacts = contacts;
        this.sends = sends;
        this.consents = consents;
        this.agencyPlan = agencyPlan;
    }

    /** Une agence a peu de campagnes : l'état et le canal se filtrent ici, pas en base. */
    @Transactional(readOnly = true)
    public PageView<CampaignView> list(
            String q, CampaignState state, CampaignChannel channel, int page, int size) {
        LocalDate today = LocalDate.now();
        List<CampaignEntity> found =
                named(q).stream()
                        .filter(c -> channel == null || channel == c.getChannel())
                        .filter(c -> state == null || state == CampaignState.of(c, today))
                        .toList();
        PageRequest request = PeopleService.page(page, size);
        int from = (int) Math.min(found.size(), request.getOffset());
        int to = Math.min(found.size(), from + request.getPageSize());
        return new PageView<>(
                views(found.subList(from, to)),
                request.getPageNumber(),
                request.getPageSize(),
                found.size(),
                (found.size() + request.getPageSize() - 1) / request.getPageSize());
    }

    @Transactional(readOnly = true)
    public Summary summary(String q, CampaignChannel channel) {
        LocalDate today = LocalDate.now();
        List<CampaignEntity> all = named("");
        List<CampaignView> figures = views(all);
        Map<CampaignState, Long> matching =
                named(q).stream()
                        .filter(c -> channel == null || channel == c.getChannel())
                        .collect(
                                Collectors.groupingBy(
                                        c -> CampaignState.of(c, today), Collectors.counting()));
        long open =
                all.stream().filter(c -> CampaignState.of(c, today) != CampaignState.ENDED).count();
        return new Summary(
                all.size(),
                all.stream()
                        .filter(c -> CampaignState.of(c, today) == CampaignState.ACTIVE)
                        .count(),
                figures.stream().mapToLong(CampaignView::leads).sum(),
                figures.stream().mapToLong(CampaignView::qualified).sum(),
                figures.stream().mapToLong(CampaignView::won).sum(),
                matching.values().stream().mapToLong(Long::longValue).sum(),
                matching.getOrDefault(CampaignState.ACTIVE, 0L),
                matching.getOrDefault(CampaignState.UPCOMING, 0L),
                matching.getOrDefault(CampaignState.ENDED, 0L),
                all.stream()
                        .map(CampaignEntity::getChannel)
                        .filter(c -> c != null)
                        .distinct()
                        .sorted()
                        .toList(),
                limit(agencyPlan.of(PeopleService.org()), open));
    }

    /** Ce que chaque canal a rapporté, du plus de leads au moins. */
    @Transactional(readOnly = true)
    public List<ChannelRow> channels() {
        boolean manager = AccessPolicy.isManagerOrAdmin();
        List<CampaignEntity> all = named("");
        Map<Long, CampaignView> figures =
                views(all).stream()
                        .collect(Collectors.toMap(CampaignView::id, Function.identity()));
        Map<CampaignChannel, List<CampaignEntity>> byChannel = new LinkedHashMap<>();
        all.forEach(c -> byChannel.computeIfAbsent(c.getChannel(), k -> new ArrayList<>()).add(c));
        return byChannel.entrySet().stream()
                .map(
                        e -> {
                            List<CampaignEntity> list = e.getValue();
                            List<CampaignEntity> paid =
                                    list.stream().filter(c -> c.getBudget() != null).toList();
                            return new ChannelRow(
                                    e.getKey(),
                                    list.size(),
                                    sum(list, figures, CampaignView::leads),
                                    sum(list, figures, CampaignView::qualified),
                                    sum(list, figures, CampaignView::won),
                                    manager
                                            ? paid.stream()
                                                    .mapToLong(CampaignEntity::getBudget)
                                                    .sum()
                                            : null,
                                    manager ? sum(paid, figures, CampaignView::leads) : null);
                        })
                .sorted(Comparator.comparingLong(ChannelRow::leads).reversed())
                .toList();
    }

    @Transactional(readOnly = true)
    public CampaignView get(Long id) {
        return views(List.of(require(id))).get(0);
    }

    /** Les contacts sont contrôlés avant toute écriture : un seul refusé, et rien n'est créé. */
    @Transactional
    public CampaignView create(CampaignRequest request) {
        requireManager();
        List<ContactEntity> enrolled =
                request.contactIds() == null
                        ? List.of()
                        : new LinkedHashSet<>(request.contactIds())
                                .stream().map(this::enrollable).toList();
        CampaignEntity c = new CampaignEntity();
        c.setOrgId(PeopleService.org());
        CampaignView created = save(c, request, false);
        enrolled.forEach(contact -> link(created.id(), contact.getId()));
        return created;
    }

    @Transactional
    public CampaignView update(Long id, CampaignRequest request) {
        requireManager();
        CampaignEntity c = require(id);
        return save(c, request, CampaignState.of(c, LocalDate.now()) != CampaignState.ENDED);
    }

    @Transactional(readOnly = true)
    public Overview overview(Long id) {
        require(id);
        String org = PeopleService.org();
        boolean manager = AccessPolicy.isManagerOrAdmin();
        List<StepView> steps =
                campaigns.steps(org, id).stream()
                        .map(s -> new StepView(s.getStatusCode(), s.getStatus(), s.getLeads()))
                        .sorted(
                                Comparator.comparing(
                                                StepView::status,
                                                Comparator.nullsLast(Comparator.naturalOrder()))
                                        .thenComparing(
                                                Comparator.comparingLong(StepView::leads)
                                                        .reversed()))
                        .toList();
        return new Overview(
                steps,
                manager ? agents(org, id) : List.of(),
                campaigns
                        .leads(org, id, PageRequest.of(0, LATEST_LEADS))
                        .map(CampaignService::lead)
                        .getContent(),
                contacts.findOfCampaign(org, id, PageRequest.of(0, 1)).getTotalElements(),
                manager
                        ? sends.findFirstByCampaignIdOrderByCreatedAtDescIdDesc(id)
                                .map(SendView::of)
                                .orElse(null)
                        : null);
    }

    @Transactional(readOnly = true)
    public Leads leads(Long id, LeadFilter filter, int page, int size) {
        CampaignView c = get(id);
        String org = PeopleService.org();
        Pageable request =
                PageRequest.of(Math.max(0, page), PeopleService.page(0, size).getPageSize());
        Page<Dossier> found =
                switch (filter == null ? LeadFilter.ALL : filter) {
                    case ALL -> campaigns.leads(org, id, request);
                    case QUALIFIED -> campaigns.qualifiedLeads(org, id, request);
                    case WON -> campaigns.leadsIn(org, id, DossierStatus.WON, request);
                    case LOST -> campaigns.leadsIn(org, id, DossierStatus.LOST, request);
                };
        CampaignRepository.Figures f =
                campaigns.figures(org, List.of(id)).stream().findFirst().orElse(null);
        return new Leads(
                PeopleService.view(found, found.map(CampaignService::lead).getContent()),
                c.leads(),
                c.qualified(),
                c.won(),
                f == null ? 0 : f.getLost());
    }

    @Transactional(readOnly = true)
    public PageView<EnrolledView> contacts(Long id, int page, int size) {
        require(id);
        Page<ContactEntity> found =
                contacts.findOfCampaign(PeopleService.org(), id, PeopleService.page(page, size));
        return PeopleService.view(found, found.map(this::enrolled).getContent());
    }

    /** Part des inscrits qui ont confirmé leur accord pour recevoir des propositions. */
    @Transactional(readOnly = true)
    public ConsentSummary consents(Long id) {
        require(id);
        String org = PeopleService.org();
        Page<ContactEntity> found =
                contacts.findOfCampaign(org, id, PageRequest.of(0, MAX_CONTACTS));
        if (found.getTotalElements() > MAX_CONTACTS) {
            return new ConsentSummary(found.getTotalElements(), null);
        }
        return new ConsentSummary(
                found.getTotalElements(),
                found.stream().filter(c -> consents.confirmed(org, c.getId())).count());
    }

    /**
     * Contacts qu'on peut inscrire, par nom, e-mail ou téléphone.
     *
     * @param campaignId campagne dont on écarte les inscrits ; vide à la création
     */
    @Transactional(readOnly = true)
    public PageView<EnrolledView> candidates(String q, Long campaignId, int size) {
        if (campaignId != null) {
            require(campaignId);
        }
        Page<ContactEntity> found =
                contacts.findCampaignCandidates(
                        PeopleService.org(),
                        PeopleService.likePerson(q == null ? "" : q),
                        campaignId == null ? -1L : campaignId,
                        PeopleService.page(0, Math.min(MAX_CANDIDATES, size)));
        return PeopleService.view(found, found.map(this::enrolled).getContent());
    }

    /** Inscrire deux fois le même contact ne change rien. */
    @Transactional
    public void addContact(Long id, Long contactId) {
        require(id);
        enrollable(contactId);
        if (members.findByCampaignIdAndContactId(id, contactId).isEmpty()) {
            link(id, contactId);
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

    /**
     * @param wasOpen la campagne comptait déjà dans la limite du niveau
     */
    private CampaignView save(CampaignEntity c, CampaignRequest request, boolean wasOpen) {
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
        LocalDate today = LocalDate.now();
        boolean open = request.endsOn() == null || !request.endsOn().isBefore(today);
        if (open && !wasOpen) {
            Limit limit =
                    limit(
                            agencyPlan.fresh(PeopleService.org()),
                            campaigns.countOpen(PeopleService.org(), today));
            if (limit.reached()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "CAMPAIGN_LIMIT: " + limit.message());
            }
        }
        c.setName(request.name().strip());
        c.setStartsOn(request.startsOn());
        c.setEndsOn(request.endsOn());
        c.setChannel(request.channel());
        c.setGoal(request.goalMetric(), request.goalTarget());
        c.setBudget(request.budget());
        return views(List.of(campaigns.saveAndFlush(c))).get(0);
    }

    /** Campagnes en cours ou à venir que le niveau de l'agence permet (SF-08). */
    static Limit limit(AgencyPlan.Effective plan, long open) {
        int max = plan.limits().activeCampaigns();
        if (max < 0 || open < max) {
            return new Limit(max, open, false, null);
        }
        String allowed = max + (max > 1 ? " campagnes" : " campagne") + " en cours ou à venir.";
        if (!plan.paid()) {
            return new Limit(max, open, true, "Votre essai permet " + allowed);
        }
        Plan current = plan.quotaPlan();
        String next =
                Arrays.stream(Plan.values())
                        .filter(p -> p.ordinal() > current.ordinal())
                        .filter(
                                p -> {
                                    int more = PlanLimits.of(p).activeCampaigns();
                                    return more < 0 || more > max;
                                })
                        .findFirst()
                        .map(
                                p -> {
                                    int more = PlanLimits.of(p).activeCampaigns();
                                    return " Passez au niveau "
                                            + p.label()
                                            + (more < 0
                                                    ? " pour ne plus avoir de limite."
                                                    : " pour en ouvrir jusqu'à " + more + ".");
                                })
                        .orElse("");
        return new Limit(
                max, open, true, "Le niveau " + current.label() + " permet " + allowed + next);
    }

    private List<CampaignEntity> named(String q) {
        return campaigns
                .search(
                        PeopleService.org(),
                        PeopleService.like(q == null ? "" : q),
                        Pageable.unpaged())
                .getContent();
    }

    private static long sum(
            List<CampaignEntity> list,
            Map<Long, CampaignView> figures,
            ToLongFunction<CampaignView> figure) {
        return list.stream().mapToLong(c -> figure.applyAsLong(figures.get(c.getId()))).sum();
    }

    /** Un agent peut porter plusieurs écritures de son nom : on le compte une fois. */
    private List<AgentView> agents(String org, Long id) {
        Map<String, AgentView> byAgent = new LinkedHashMap<>();
        for (CampaignRepository.AgentCount a : campaigns.agents(org, id)) {
            String key = a.getAgentId() == null ? "" : a.getAgentId();
            String name = a.getAgentName() == null ? a.getAgentId() : a.getAgentName();
            byAgent.merge(
                    key,
                    new AgentView(name, a.getLeads(), a.getQualified(), a.getWon()),
                    (x, y) ->
                            new AgentView(
                                    x.name() == null ? y.name() : x.name(),
                                    x.leads() + y.leads(),
                                    x.qualified() + y.qualified(),
                                    x.won() + y.won()));
        }
        return byAgent.values().stream()
                .sorted(Comparator.comparingLong(AgentView::leads).reversed())
                .toList();
    }

    private static LeadView lead(Dossier d) {
        return new LeadView(
                d.getId(),
                d.getLeadName(),
                d.getCaseType(),
                d.getStatusCode(),
                d.getStatus(),
                d.getOpportunityId() != null,
                d.getAssignedToName() == null ? d.getAssignedTo() : d.getAssignedToName(),
                d.getCreatedAt());
    }

    private EnrolledView enrolled(ContactEntity c) {
        return new EnrolledView(
                c.getId(),
                c.getDisplayName(),
                c.getPhone(),
                c.getEmail(),
                consents.confirmed(PeopleService.org(), c.getId()));
    }

    private List<CampaignView> views(List<CampaignEntity> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        boolean manager = AccessPolicy.isManagerOrAdmin();
        LocalDate today = LocalDate.now();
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
                                    CampaignState.of(c, today),
                                    c.getChannel(),
                                    c.getGoalMetric(),
                                    c.getGoalTarget(),
                                    manager ? c.getBudget() : null,
                                    f == null ? 0 : f.getLeads(),
                                    f == null ? 0 : f.getQualified(),
                                    f == null ? 0 : f.getWon());
                        })
                .toList();
    }

    private ContactEntity enrollable(Long contactId) {
        ContactEntity contact = requireContact(contactId);
        if (contact.isConfidential()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Un propriétaire confidentiel ne s'inscrit pas dans une campagne.");
        }
        return contact;
    }

    private void link(Long id, Long contactId) {
        CampaignContactEntity link = new CampaignContactEntity();
        link.setOrgId(PeopleService.org());
        link.setCampaignId(id);
        link.setContactId(contactId);
        members.save(link);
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
