package com.example.backend.deals;

import com.example.backend.entity.ClientAuthToken;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.DossierSource;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.people.CampaignRepository;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.people.CustomerContactEntity;
import com.example.backend.people.CustomerContactRepository;
import com.example.backend.people.CustomerEntity;
import com.example.backend.people.CustomerRepository;
import com.example.backend.people.LeadEntity;
import com.example.backend.people.LeadRepository;
import com.example.backend.people.PhoneNumbers;
import com.example.backend.people.SocieteRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.PartiePrenanteRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.security.DossierScope;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Contacts, clients et comptes de l'agence (ADR 0015), pour les écrans. Le filtre d'agence et « mes
 * dossiers » s'appliquent à toutes les lectures.
 */
@Service
public class PeopleService {

    private static final int MAX_PAGE = 100;

    /** Cycle de vie du compte ; clos est définitif. */
    private static final Map<AccountEntity.Status, Set<AccountEntity.Status>> NEXT =
            Map.of(
                    AccountEntity.Status.OPEN,
                    Set.of(AccountEntity.Status.ACTIVE, AccountEntity.Status.CLOSED),
                    AccountEntity.Status.ACTIVE,
                    Set.of(AccountEntity.Status.SUSPENDED, AccountEntity.Status.CLOSED),
                    AccountEntity.Status.SUSPENDED,
                    Set.of(AccountEntity.Status.ACTIVE, AccountEntity.Status.CLOSED),
                    AccountEntity.Status.CLOSED,
                    Set.of());

    public record ContactView(
            Long id,
            String displayName,
            String firstName,
            String lastName,
            String phone,
            String email,
            String address,
            LocalDateTime createdAt,
            boolean confidential,
            LocalDateTime archivedAt) {

        static ContactView of(ContactEntity c) {
            if (!seen(c)) {
                return new ContactView(
                        c.getId(),
                        DealConversionService.CONFIDENTIAL,
                        null,
                        null,
                        null,
                        null,
                        null,
                        c.getCreatedAt(),
                        true,
                        c.getArchivedAt());
            }
            return new ContactView(
                    c.getId(),
                    c.getDisplayName(),
                    c.getFirstName(),
                    c.getLastName(),
                    c.getPhone(),
                    c.getEmail(),
                    c.getAddress(),
                    c.getCreatedAt(),
                    c.isConfidential(),
                    c.getArchivedAt());
        }
    }

    /** Personne qui s'est manifestée, pas encore qualifiée ; son statut est celui du dossier. */
    public record LeadView(
            Long dossierId,
            String name,
            String phone,
            String email,
            String leadSource,
            String source,
            String statusCode,
            String agent,
            LocalDateTime createdAt) {

        static LeadView of(Dossier d) {
            return new LeadView(
                    d.getId(),
                    d.getLeadName(),
                    d.getLeadPhone(),
                    d.getLeadEmail(),
                    d.getLeadSource(),
                    d.getSource() == null || d.getSource() == DossierSource.UNKNOWN
                            ? null
                            : d.getSource().name(),
                    d.getStatusCode(),
                    d.getAssignedToName(),
                    d.getCreatedAt());
        }
    }

    /** État d'une affaire, lu sur le statut de son dossier. */
    public enum DealState {
        OPEN,
        WON,
        LOST;

        List<DossierStatus> statuses() {
            return switch (this) {
                case WON -> List.of(DossierStatus.WON);
                case LOST -> List.of(DossierStatus.LOST);
                case OPEN ->
                        Stream.of(DossierStatus.values())
                                .filter(s -> s != DossierStatus.WON && s != DossierStatus.LOST)
                                .toList();
            };
        }
    }

    public record OpportunityView(
            Long id,
            OpportunityEntity.Kind kind,
            Long dossierId,
            String name,
            String statusCode,
            String agent,
            LocalDateTime createdAt) {}

    public record DossierLine(
            Long id, String caseType, String statusCode, String agent, LocalDateTime createdAt) {

        static DossierLine of(Dossier d) {
            return new DossierLine(
                    d.getId(),
                    d.getCaseType(),
                    d.getStatusCode(),
                    d.getAssignedToName(),
                    d.getCreatedAt());
        }
    }

    /**
     * Compte d'un client ; {@code property} : titre du bien (ou quartier et ville), {@code agent} :
     * l'agent qui suit le dossier de l'affaire.
     */
    public record AccountView(
            Long id,
            AccountEntity.Kind kind,
            AccountEntity.Status status,
            Long dossierId,
            LocalDateTime openedAt,
            LocalDateTime closedAt,
            String closeReason,
            List<AccountEntity.Status> next,
            String property,
            String agent) {}

    /**
     * Accès du client à son espace : {@code ACTIVE} (un lien valable, jusqu'à {@code until}),
     * {@code EXPIRED} (des liens, tous expirés ou retirés) ou {@code NONE} (jamais envoyé).
     */
    public record ClientSpaceAccess(String state, LocalDateTime until) {}

    public record CustomerContactView(
            Long contactId, String displayName, CustomerContactEntity.Role role) {}

    public record CustomerView(
            Long id,
            String displayName,
            boolean active,
            List<CustomerContactView> contacts,
            List<AccountView> accounts,
            ClientSpaceAccess space) {}

    public record ContactSheet(
            ContactView contact,
            CompanyService.CompanyView company,
            List<DossierLine> dossiers,
            List<CustomerView> customers,
            List<RolePeriod> roles) {}

    /** Rôle d'un contact dans un dossier ; {@code to} vide : toujours en cours. */
    public record RolePeriod(Long dossierId, String role, LocalDateTime from, LocalDateTime to) {}

    public record CampaignRef(Long id, String name) {}

    public record RoleView(ContactView contact, String role) {}

    /** Personnes et affaire d'un dossier ; {@code candidates} : contacts connus à proposer. */
    public record DealView(
            boolean converted,
            OpportunityEntity.Kind kind,
            ContactView contact,
            List<RoleView> others,
            List<AccountView> accounts,
            List<ContactView> candidates,
            boolean fromLead,
            CampaignRef campaign,
            SaleView sale) {}

    /** Bien et prix d'une affaire gagnée ; {@code null} tant qu'elle ne l'est pas. */
    public record SaleView(
            Long annonceId,
            String title,
            java.math.BigDecimal finalPrice,
            java.time.LocalDate closedOn) {}

    public record PageView<T>(
            List<T> content, int page, int size, long totalElements, int totalPages) {}

    private PartiePrenanteRepository parties;

    @org.springframework.beans.factory.annotation.Autowired
    void setParties(PartiePrenanteRepository parties) {
        this.parties = parties;
    }

    private List<RolePeriod> rolesOf(Long contactId) {
        String only = DossierScope.isRestricted() ? DossierScope.userId() : null;
        return parties.rolesOf(org(), contactId, only).stream()
                .map(
                        r ->
                                new RolePeriod(
                                        ((Number) r[0]).longValue(),
                                        (String) r[1],
                                        time(r[2]),
                                        time(r[3])))
                .toList();
    }

    private static LocalDateTime time(Object v) {
        return com.example.backend.util.DbTime.fromDb(v);
    }

    private final DossierRepository dossiers;
    private final LeadRepository leads;
    private final ContactRepository contacts;
    private final CustomerRepository customers;
    private final CustomerContactRepository customerContacts;
    private final OpportunityRepository opportunities;
    private final ContactOpportunityRepository roles;
    private final AccountRepository accounts;
    private final DealConversionService conversion;
    private final CampaignRepository campaigns;
    private final SocieteRepository companies;

    private final com.example.backend.repository.AnnonceRepository annonces;
    private final com.example.backend.repository.PropertyRepository properties;
    private final com.example.backend.repository.ClientAuthTokenRepository spaceLinks;

    public PeopleService(
            DossierRepository dossiers,
            LeadRepository leads,
            ContactRepository contacts,
            CustomerRepository customers,
            CustomerContactRepository customerContacts,
            OpportunityRepository opportunities,
            ContactOpportunityRepository roles,
            AccountRepository accounts,
            DealConversionService conversion,
            CampaignRepository campaigns,
            SocieteRepository companies,
            com.example.backend.repository.AnnonceRepository annonces,
            com.example.backend.repository.PropertyRepository properties,
            com.example.backend.repository.ClientAuthTokenRepository spaceLinks) {
        this.dossiers = dossiers;
        this.leads = leads;
        this.contacts = contacts;
        this.customers = customers;
        this.customerContacts = customerContacts;
        this.opportunities = opportunities;
        this.roles = roles;
        this.accounts = accounts;
        this.conversion = conversion;
        this.campaigns = campaigns;
        this.companies = companies;
        this.annonces = annonces;
        this.properties = properties;
        this.spaceLinks = spaceLinks;
    }

    @Transactional(readOnly = true)
    public PageView<ContactView> contacts(String q, int page, int size) {
        return contacts(q, page, size, false);
    }

    /** {@code archived} : les contacts archivés seulement (SF-03, D8). */
    @Transactional(readOnly = true)
    public PageView<ContactView> contacts(String q, int page, int size, boolean archived) {
        PageRequest request = page(page, size);
        String user = CurrentUser.id().orElse("");
        boolean all = AccessPolicy.isManagerOrAdmin();
        boolean blank = q == null || q.isBlank();
        Page<ContactEntity> found;
        if (archived) {
            found =
                    blank
                            ? contacts.findArchived(org(), user, all, request)
                            : contacts.searchArchived(org(), likePerson(q), user, all, request);
        } else {
            found =
                    blank
                            ? contacts.findActive(org(), user, all, request)
                            : contacts.search(org(), likePerson(q), user, all, request);
        }
        return view(found, found.map(ContactView::of).getContent());
    }

    /**
     * Archive un contact (SF-03, D8) : il sort de la liste, des propositions et des campagnes, mais
     * rien n'est effacé ; sa fiche reste ouverte depuis ses dossiers.
     */
    @Transactional
    public ContactView archive(Long id) {
        ContactEntity c = requireContact(id);
        c.setArchivedAt(LocalDateTime.now());
        return ContactView.of(contacts.save(c));
    }

    /** Le contact archivé revient dans la liste. */
    @Transactional
    public ContactView restore(Long id) {
        ContactEntity c = requireContactArchivedOrNot(id);
        c.setArchivedAt(null);
        return ContactView.of(contacts.save(c));
    }

    @Transactional(readOnly = true)
    public ContactSheet contact(Long id) {
        ContactEntity contact = requireContactArchivedOrNot(id);
        List<Long> customerIds =
                customerContacts.findByContactIdOrderById(id).stream()
                        .map(CustomerContactEntity::getCustomerId)
                        .distinct()
                        .toList();
        return new ContactSheet(
                ContactView.of(contact),
                contact.getSocieteId() == null
                        ? null
                        : companies
                                .findById(contact.getSocieteId())
                                .map(CompanyService.CompanyView::of)
                                .orElse(null),
                dossiers.findByContact(org(), id).stream().map(DossierLine::of).toList(),
                customerViews(customers.findAllById(customerIds)),
                rolesOf(id));
    }

    /**
     * Champ absent : inchangé ; vide : effacé. Le nom affiché ne peut pas être effacé. Les dossiers
     * de la personne suivent ({@link ContactIdentityListener}) : leur cache est vidé.
     */
    @org.springframework.cache.annotation.CacheEvict(value = "dossier", allEntries = true)
    @Transactional
    public ContactView update(Long id, ContactPatch patch) {
        ContactEntity c = requireContact(id);
        if (patch.displayName() != null) {
            if (patch.displayName().isBlank()) {
                throw new IllegalArgumentException("Le nom du contact est obligatoire.");
            }
            c.setDisplayName(patch.displayName().strip());
        }
        if (patch.phone() != null) {
            c.setPhone(blankToNull(patch.phone()));
        }
        if (patch.email() != null) {
            c.setEmail(blankToNull(patch.email()));
        }
        if (patch.address() != null) {
            c.setAddress(blankToNull(patch.address()));
        }
        if (Boolean.TRUE.equals(patch.confidential()) && !c.isConfidential()) {
            throw new IllegalArgumentException(
                    "Un contact se marque confidentiel à la saisie : ce nom est déjà partagé.");
        }
        if (Boolean.FALSE.equals(patch.confidential()) && c.isConfidential()) {
            c.setConfidential(false);
            for (CustomerContactEntity link : customerContacts.findByContactIdOrderById(id)) {
                customers
                        .findById(link.getCustomerId())
                        .filter(x -> DealConversionService.CONFIDENTIAL.equals(x.getDisplayName()))
                        .ifPresent(x -> x.setDisplayName(c.getDisplayName()));
            }
        }
        return ContactView.of(contacts.save(c));
    }

    @Transactional(readOnly = true)
    public PageView<LeadView> leads(String q, int page, int size) {
        Page<Dossier> found =
                dossiers.findLeads(
                        org(),
                        q == null || q.isBlank() ? "%" : likePerson(q),
                        page(page, size).withSort(Sort.unsorted()));
        return view(found, found.map(LeadView::of).getContent());
    }

    @Transactional(readOnly = true)
    public PageView<OpportunityView> deals(
            String q, OpportunityEntity.Kind kind, DealState state, int page, int size) {
        Page<Dossier> found =
                dossiers.findDeals(
                        org(),
                        kind == null ? List.of(OpportunityEntity.Kind.values()) : List.of(kind),
                        state.statuses(),
                        q == null || q.isBlank() ? "%" : likePerson(q),
                        page(page, size).withSort(Sort.unsorted()));
        Map<Long, OpportunityEntity.Kind> kinds =
                opportunities
                        .findAllById(found.map(Dossier::getOpportunityId).getContent())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        OpportunityEntity::getId, OpportunityEntity::getKind));
        return view(
                found,
                found.map(
                                d ->
                                        new OpportunityView(
                                                d.getOpportunityId(),
                                                kinds.get(d.getOpportunityId()),
                                                d.getId(),
                                                d.getLeadName(),
                                                d.getStatusCode(),
                                                d.getAssignedToName(),
                                                d.getCreatedAt()))
                        .getContent());
    }

    @Transactional(readOnly = true)
    public PageView<CustomerView> customers(String q, int page, int size) {
        Page<CustomerEntity> found =
                customers.search(org(), q == null ? "%" : like(q), page(page, size));
        return view(found, customerViews(found.getContent()));
    }

    @Transactional(readOnly = true)
    public DealView deal(Long dossierId) {
        Dossier d = requireDossier(dossierId);
        LeadEntity lead = d.getLeadId() == null ? null : leads.findById(d.getLeadId()).orElse(null);
        List<ContactOpportunityEntity> links =
                d.getOpportunityId() == null
                        ? List.of()
                        : roles.findByOpportunityIdOrderById(d.getOpportunityId());
        Long mainId =
                !links.isEmpty()
                        ? links.get(0).getContactId()
                        : lead == null ? d.getContactId() : lead.getContactId();
        // Copropriétaires du bien, puis rôles en cours du dossier : chaque personne et rôle une
        // fois.
        Set<Map.Entry<Long, String>> others = new java.util.LinkedHashSet<>();
        links.stream().skip(1).forEach(l -> others.add(Map.entry(l.getContactId(), "OWNER")));
        if (d.getOpportunityId() != null) {
            parties.findByDossierId(d.getId()).stream()
                    .filter(p -> p.getContactId() != null && !p.getContactId().equals(mainId))
                    .forEach(p -> others.add(Map.entry(p.getContactId(), p.getRole().name())));
        }
        Map<Long, ContactEntity> known =
                contacts
                        .findAllById(others.stream().map(Map.Entry::getKey).distinct().toList())
                        .stream()
                        .collect(Collectors.toMap(ContactEntity::getId, Function.identity()));
        ContactEntity main = mainId == null ? null : contacts.findById(mainId).orElse(null);
        String email = d.getLeadEmail() == null ? "" : d.getLeadEmail().strip();
        List<String> phones = PhoneNumbers.variants(d.getLeadPhone());
        // Les valeurs vides ne doivent rapprocher personne : « - » n'est le numéro de personne.
        List<ContactView> candidates =
                contacts
                        .findMatching(
                                org(),
                                phones.isEmpty() ? List.of("-") : phones,
                                email.isEmpty() ? "-" : email.toLowerCase(Locale.ROOT))
                        .stream()
                        .filter(c -> !c.getId().equals(mainId))
                        .filter(c -> !c.isConfidential())
                        .map(ContactView::of)
                        .toList();
        return new DealView(
                d.getOpportunityId() != null,
                d.getOpportunityId() == null
                        ? null
                        : opportunities
                                .findById(d.getOpportunityId())
                                .map(OpportunityEntity::getKind)
                                .orElse(null),
                main == null ? null : ContactView.of(main),
                others.stream()
                        .filter(o -> known.containsKey(o.getKey()))
                        .map(o -> new RoleView(ContactView.of(known.get(o.getKey())), o.getValue()))
                        .toList(),
                d.getOpportunityId() == null
                        ? List.of()
                        : accountViews(accounts.findByOpportunityIdOrderById(d.getOpportunityId())),
                candidates,
                lead != null,
                lead == null || lead.getCampaignId() == null
                        ? null
                        : campaigns
                                .findById(lead.getCampaignId())
                                .map(c -> new CampaignRef(c.getId(), c.getName()))
                                .orElse(null),
                sale(d));
    }

    private SaleView sale(Dossier d) {
        if (d.getOpportunityId() == null || d.getStatus() != DossierStatus.WON) {
            return null;
        }
        return opportunities
                .findById(d.getOpportunityId())
                .filter(o -> o.getFinalPrice() != null)
                .map(
                        o ->
                                new SaleView(
                                        o.getAnnonceId(),
                                        o.getAnnonceId() == null
                                                ? null
                                                : annonces.findById(o.getAnnonceId())
                                                        .map(a -> a.getTitle())
                                                        .orElse(null),
                                        o.getFinalPrice(),
                                        o.getClosedOn()))
                .orElse(null);
    }

    /** Campagne d'où vient ce lead ; {@code null} : aucune. */
    @Transactional
    public DealView chooseCampaign(Long dossierId, Long campaignId) {
        Dossier d = requireDossier(dossierId);
        LeadEntity lead = d.getLeadId() == null ? null : leads.findById(d.getLeadId()).orElse(null);
        if (lead == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Un mandat ne vient pas d'un lead de campagne.");
        }
        if (campaignId != null
                && campaigns
                        .findById(campaignId)
                        .filter(c -> org().equals(c.getOrgId()))
                        .isEmpty()) {
            throw new EntityNotFoundException("Campagne introuvable");
        }
        lead.setCampaignId(campaignId);
        leads.saveAndFlush(lead);
        return deal(dossierId);
    }

    /** Société du contact ; {@code null} : aucune. */
    @Transactional
    public ContactSheet chooseCompany(Long contactId, Long companyId) {
        ContactEntity contact = requireContact(contactId);
        if (companyId != null
                && companies
                        .findById(companyId)
                        .filter(c -> org().equals(c.getOrgId()))
                        .isEmpty()) {
            throw new EntityNotFoundException("Société introuvable");
        }
        contact.setSocieteId(companyId);
        contacts.saveAndFlush(contact);
        return contact(contactId);
    }

    @Transactional
    public DealView chooseContact(Long dossierId, Long contactId) {
        Dossier d = requireDossier(dossierId);
        ContactEntity chosen = requireContact(contactId);
        if (chosen.isConfidential() || conversion.isConfidential(d)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Un propriétaire confidentiel ne se choisit pas comme contact d'un dossier.");
        }
        conversion.chooseContact(d, chosen);
        return deal(dossierId);
    }

    @Transactional
    public AccountView changeStatus(Long id, AccountEntity.Status target, String reason) {
        AccountEntity a =
                accounts.findById(id)
                        .filter(x -> org().equals(x.getOrgId()))
                        .orElseThrow(() -> new EntityNotFoundException("Compte introuvable"));
        if (!NEXT.get(a.getStatus()).contains(target)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Ce changement d'état n'est pas possible.");
        }
        if (target == AccountEntity.Status.CLOSED) {
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("Le motif de clôture est obligatoire.");
            }
            a.setClosedAt(LocalDateTime.now());
            a.setCloseReason(reason.strip());
        }
        a.setStatus(target);
        return accountViews(List.of(accounts.save(a))).get(0);
    }

    public record ContactPatch(
            @jakarta.validation.constraints.Size(max = 255) String displayName,
            @jakarta.validation.constraints.Size(max = 50) String phone,
            @jakarta.validation.constraints.Email @jakarta.validation.constraints.Size(max = 255)
                    String email,
            @jakarta.validation.constraints.Size(max = 500) String address,
            Boolean confidential) {}

    private List<CustomerView> customerViews(List<CustomerEntity> found) {
        List<Long> ids = found.stream().map(CustomerEntity::getId).toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        List<CustomerContactEntity> links = customerContacts.findByCustomerIdInOrderById(ids);
        Map<Long, ContactEntity> people =
                contacts
                        .findAllById(
                                links.stream()
                                        .map(CustomerContactEntity::getContactId)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(Collectors.toMap(ContactEntity::getId, Function.identity()));
        List<AccountEntity> owned = accounts.findByCustomerIdInOrderByOpenedAtDesc(ids);
        List<AccountView> views = accountViews(owned);
        Map<Long, List<ClientAuthToken>> byContact = new java.util.HashMap<>();
        Map<Long, List<ClientAuthToken>> byDossier = new java.util.HashMap<>();
        List<Long> contactIds =
                links.stream().map(CustomerContactEntity::getContactId).distinct().toList();
        List<Long> dossierIds =
                views.stream()
                        .map(AccountView::dossierId)
                        .filter(java.util.Objects::nonNull)
                        .distinct()
                        .toList();
        if (!contactIds.isEmpty()) {
            spaceLinks
                    .findByOrgIdAndContactIdIn(org(), contactIds)
                    .forEach(
                            t ->
                                    byContact
                                            .computeIfAbsent(
                                                    t.getContactId(),
                                                    k -> new java.util.ArrayList<>())
                                            .add(t));
        }
        if (!dossierIds.isEmpty()) {
            spaceLinks
                    .findByOrgIdAndDossierIdIn(org(), dossierIds)
                    .forEach(
                            t ->
                                    byDossier
                                            .computeIfAbsent(
                                                    t.getDossierId(),
                                                    k -> new java.util.ArrayList<>())
                                            .add(t));
        }
        LocalDateTime now = LocalDateTime.now();
        return found.stream()
                .map(
                        c -> {
                            List<AccountView> mine = new java.util.ArrayList<>();
                            for (int i = 0; i < owned.size(); i++) {
                                if (owned.get(i).getCustomerId().equals(c.getId())) {
                                    mine.add(views.get(i));
                                }
                            }
                            List<ClientAuthToken> tokens =
                                    Stream.concat(
                                                    links.stream()
                                                            .filter(
                                                                    l ->
                                                                            l.getCustomerId()
                                                                                    .equals(
                                                                                            c
                                                                                                    .getId()))
                                                            .flatMap(
                                                                    l ->
                                                                            byContact
                                                                                    .getOrDefault(
                                                                                            l
                                                                                                    .getContactId(),
                                                                                            List
                                                                                                    .of())
                                                                                    .stream()),
                                                    mine.stream()
                                                            .filter(a -> a.dossierId() != null)
                                                            .flatMap(
                                                                    a ->
                                                                            byDossier
                                                                                    .getOrDefault(
                                                                                            a
                                                                                                    .dossierId(),
                                                                                            List
                                                                                                    .of())
                                                                                    .stream()))
                                            .toList();
                            return new CustomerView(
                                    c.getId(),
                                    c.getDisplayName(),
                                    mine.stream()
                                            .anyMatch(
                                                    a -> a.status() != AccountEntity.Status.CLOSED),
                                    links.stream()
                                            .filter(l -> l.getCustomerId().equals(c.getId()))
                                            .filter(l -> people.containsKey(l.getContactId()))
                                            .map(
                                                    l ->
                                                            new CustomerContactView(
                                                                    l.getContactId(),
                                                                    ContactView.of(
                                                                                    people.get(
                                                                                            l
                                                                                                    .getContactId()))
                                                                            .displayName(),
                                                                    l.getRole()))
                                            .toList(),
                                    mine,
                                    access(tokens, now));
                        })
                .toList();
    }

    /** Vues des comptes, dans l'ordre reçu : dossier, agent et bien lus en trois requêtes. */
    private List<AccountView> accountViews(List<AccountEntity> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        List<Long> deals = list.stream().map(AccountEntity::getOpportunityId).distinct().toList();
        Map<Long, Dossier> byDeal =
                dossiers.findByOpportunityIdIn(deals).stream()
                        .collect(
                                Collectors.toMap(
                                        Dossier::getOpportunityId,
                                        Function.identity(),
                                        (x, y) -> x));
        List<Long> propertyIds =
                list.stream()
                        .map(AccountEntity::getPropertyId)
                        .filter(java.util.Objects::nonNull)
                        .distinct()
                        .toList();
        Map<Long, String> titles =
                propertyIds.isEmpty()
                        ? Map.of()
                        : properties.findAllById(propertyIds).stream()
                                .filter(p -> org().equals(p.getOrgId()))
                                .collect(
                                        Collectors.toMap(
                                                PropertyEntity::getId,
                                                PeopleService::propertyLabel));
        return list.stream()
                .map(
                        a -> {
                            Dossier d = byDeal.get(a.getOpportunityId());
                            return new AccountView(
                                    a.getId(),
                                    a.getKind(),
                                    a.getStatus(),
                                    d == null ? null : d.getId(),
                                    a.getOpenedAt(),
                                    a.getClosedAt(),
                                    a.getCloseReason(),
                                    NEXT.get(a.getStatus()).stream().sorted().toList(),
                                    a.getPropertyId() == null
                                            ? null
                                            : titles.get(a.getPropertyId()),
                                    d == null ? null : d.getAssignedToName());
                        })
                .toList();
    }

    /** Titre du bien, ou à défaut son quartier et sa ville. */
    static String propertyLabel(PropertyEntity p) {
        if (p.getTitle() != null && !p.getTitle().isBlank()) {
            return p.getTitle().strip();
        }
        String place =
                Stream.of(p.getDistrict(), p.getCity())
                        .filter(v -> v != null && !v.isBlank())
                        .map(String::strip)
                        .collect(Collectors.joining(", "));
        return place.isEmpty() ? null : place;
    }

    /** Accès à l'espace client : un lien encore valable l'emporte, sinon expiré, sinon aucun. */
    static ClientSpaceAccess access(List<ClientAuthToken> tokens, LocalDateTime now) {
        if (tokens.isEmpty()) {
            return new ClientSpaceAccess("NONE", null);
        }
        return tokens.stream()
                .filter(
                        t ->
                                t.getRevokedAt() == null
                                        && t.getExpiresAt() != null
                                        && t.getExpiresAt().isAfter(now))
                .map(ClientAuthToken::getExpiresAt)
                .max(LocalDateTime::compareTo)
                .map(until -> new ClientSpaceAccess("ACTIVE", until))
                .orElse(new ClientSpaceAccess("EXPIRED", null));
    }

    static boolean seen(ContactEntity c) {
        return AccessPolicy.canSeeContact(c.isConfidential(), c.getCreatedBy());
    }

    private ContactEntity requireContact(Long id) {
        ContactEntity c = requireContactArchivedOrNot(id);
        if (c.getArchivedAt() != null) {
            throw new EntityNotFoundException("Contact introuvable");
        }
        return c;
    }

    /** La fiche d'un contact archivé reste lisible, pour pouvoir le désarchiver. */
    private ContactEntity requireContactArchivedOrNot(Long id) {
        return contacts.findById(id)
                .filter(c -> org().equals(c.getOrgId()))
                .filter(PeopleService::seen)
                .orElseThrow(() -> new EntityNotFoundException("Contact introuvable"));
    }

    private Dossier requireDossier(Long id) {
        return dossiers.findById(id)
                .filter(d -> org().equals(d.getOrgId()))
                .orElseThrow(() -> new EntityNotFoundException("Dossier introuvable"));
    }

    static String org() {
        String org = TenantContext.getOrgId();
        if (org == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        return org;
    }

    static PageRequest page(int page, int size) {
        return PageRequest.of(
                Math.max(0, page),
                Math.min(MAX_PAGE, Math.max(1, size)),
                Sort.by("displayName").and(Sort.by("id")));
    }

    /** Recherche d'une personne : nom, e-mail, ou numéro sous sa forme enregistrée. */
    static String likePerson(String q) {
        return like(com.example.backend.owner.PhoneNumbers.searchForm(q.strip()));
    }

    static String like(String q) {
        return "%"
                + q.strip()
                        .toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_")
                + "%";
    }

    static String blankToNull(String s) {
        return s.isBlank() ? null : s.strip();
    }

    static <T> PageView<T> view(Page<?> page, List<T> content) {
        return new PageView<>(
                content,
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages());
    }
}
