package com.example.backend.integrations.contacts;

import com.example.backend.deals.PeopleService;
import com.example.backend.dto.DossierCreateRequest;
import com.example.backend.entity.enums.DossierSource;
import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationAccess;
import com.example.backend.integrations.connections.IntegrationApps;
import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.IntegrationConnectors;
import com.example.backend.integrations.connections.IntegrationProduct;
import com.example.backend.integrations.connections.IntegrationProvider;
import com.example.backend.integrations.connections.IntegrationTokenService;
import com.example.backend.integrations.connections.ScopeLevel;
import com.example.backend.listingimport.AppContactImportService;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.service.DossierService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Écran « Importer des contacts » (SF-18) : le carnet Google ou Outlook du membre lu chez l'éditeur
 * sans rien garder (EX-CTC-002, R-CTC-01), l'import des contacts choisis, les groupes suivis et
 * leurs nouveaux venus, et un dossier créé dans la foulée pour un contact importé (EX-CTC-005).
 * Seules les connexions du membre lui-même servent : celle d'un autre membre répond 404.
 */
@Service
public class AppContactsService {

    /** État d'un contact du carnet vu par le membre. */
    public enum State {
        NEW,
        IMPORTED,
        /** Arrivé dans un groupe suivi depuis qu'il est suivi : à importer ou à écarter. */
        PROPOSED,
        NO_DETAILS
    }

    public record ConnectionView(
            Long id, IntegrationProvider provider, String label, String account, String status) {}

    public record GroupView(
            String id, String name, int size, boolean followed, Long followId, int proposed) {}

    public record PersonView(
            String id,
            String name,
            String phone,
            String email,
            List<String> groups,
            State state,
            Long contactId) {}

    public record BookView(
            Long connectionId,
            String label,
            String account,
            boolean truncated,
            int total,
            List<GroupView> groups,
            List<PersonView> people) {}

    public record FollowedGroup(
            Long id, Long connectionId, String app, String name, int proposed) {}

    public record ImportRequest(
            List<String> ids, List<String> follow, Map<String, String> modes, Boolean simulate) {}

    /**
     * Dossier créé pour un contact importé : acquéreur, locataire, propriétaire vendeur ou
     * bailleur.
     */
    public enum DossierKind {
        BUYER("CRM_LEAD_BUY"),
        TENANT("CRM_LEAD_RENT"),
        SELLER("CRM_MANDATE_SALE"),
        LANDLORD("CRM_MANDATE_RENT");

        final String caseType;

        DossierKind(String caseType) {
            this.caseType = caseType;
        }
    }

    public record DossierRequest(Long contactId, DossierKind kind) {}

    public record DossierCreated(Long dossierId, Long contactId, String caseType) {}

    private final IntegrationConnectionRepository connections;
    private final IntegrationConnectors connectors;
    private final IntegrationTokenService tokens;
    private final IntegrationAccess access;
    private final ContactLinkRepository links;
    private final ContactGroupFollowRepository groups;
    private final ContactGroupMemberRepository members;
    private final ContactRepository contacts;
    private final AppContactImportService importer;
    private final DossierService dossiers;
    private final PeopleService people;

    public AppContactsService(
            IntegrationConnectionRepository connections,
            IntegrationConnectors connectors,
            IntegrationTokenService tokens,
            IntegrationAccess access,
            ContactLinkRepository links,
            ContactGroupFollowRepository groups,
            ContactGroupMemberRepository members,
            ContactRepository contacts,
            AppContactImportService importer,
            DossierService dossiers,
            PeopleService people) {
        this.connections = connections;
        this.connectors = connectors;
        this.tokens = tokens;
        this.access = access;
        this.links = links;
        this.groups = groups;
        this.members = members;
        this.contacts = contacts;
        this.importer = importer;
        this.dossiers = dossiers;
        this.people = people;
    }

    /** Carnets reliés par le membre, pour choisir celui qu'il importe. */
    @Transactional(readOnly = true)
    public List<ConnectionView> connections() {
        String orgId = org();
        String me = me();
        return connections.findByOrgIdAndUserIdOrderByIdAsc(orgId, me).stream()
                .filter(c -> c.getProduct() == IntegrationProduct.CONTACTS)
                .filter(c -> c.getStatus() != ConnectionStatus.DECONNECTEE)
                .map(
                        c ->
                                new ConnectionView(
                                        c.getId(),
                                        c.getProvider(),
                                        IntegrationApps.label(c.getProvider(), c.getProduct()),
                                        c.getAccountLabel(),
                                        c.getStatus().name()))
                .toList();
    }

    /** Le carnet, lu chez l'éditeur ; rien n'est enregistré (EX-CTC-002). */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public BookView book(Long connectionId, String q, String group) {
        IntegrationConnection c = mine(connectionId);
        ContactsConnector.Book book = read(c);
        Set<String> imported = new HashSet<>();
        Map<String, Long> contactOf = new HashMap<>();
        for (ContactLink l : links.findByConnectionIdOrderByIdAsc(c.getId())) {
            if (l.getRemovedAt() == null) {
                imported.add(l.getExternalId());
                contactOf.put(l.getExternalId(), l.getContactId());
            }
        }
        List<ContactGroupFollow> followed = groups.findByConnectionIdOrderByIdAsc(c.getId());
        Map<String, ContactGroupFollow> followByGroup = new HashMap<>();
        followed.forEach(f -> followByGroup.put(f.getExternalId(), f));
        Set<String> proposed = proposed(followed, imported);

        Map<String, Integer> size = new HashMap<>();
        Map<String, Integer> pending = new HashMap<>();
        for (ContactsConnector.Person p : book.people()) {
            for (String g : p.groups()) {
                size.merge(g, 1, Integer::sum);
                if (proposed.contains(p.id())) pending.merge(g, 1, Integer::sum);
            }
        }
        List<GroupView> gs =
                book.groups().stream()
                        .map(
                                g -> {
                                    ContactGroupFollow f = followByGroup.get(g.id());
                                    return new GroupView(
                                            g.id(),
                                            g.name(),
                                            size.getOrDefault(g.id(), 0),
                                            f != null,
                                            f == null ? null : f.getId(),
                                            f == null ? 0 : pending.getOrDefault(g.id(), 0));
                                })
                        .toList();
        String needle = q == null || q.isBlank() ? null : fold(q);
        List<PersonView> list = new ArrayList<>();
        for (ContactsConnector.Person p : book.people()) {
            if (group != null && !group.isBlank() && !p.groups().contains(group)) continue;
            String name = ContactValues.name(p);
            String phone = ContactValues.phone(p);
            String email = ContactValues.email(p);
            if (needle != null
                    && !fold(name
                                    + " "
                                    + nz(email)
                                    + " "
                                    + nz(phone)
                                    + " "
                                    + String.join(" ", p.phones()))
                            .contains(needle)) {
                continue;
            }
            State s =
                    imported.contains(p.id())
                            ? State.IMPORTED
                            : !ContactValues.hasDetails(p)
                                    ? State.NO_DETAILS
                                    : proposed.contains(p.id()) ? State.PROPOSED : State.NEW;
            list.add(
                    new PersonView(
                            p.id(),
                            name,
                            phone,
                            email,
                            List.copyOf(p.groups()),
                            s,
                            contactOf.get(p.id())));
        }
        return new BookView(
                c.getId(),
                IntegrationApps.label(c.getProvider(), c.getProduct()),
                c.getAccountLabel(),
                book.truncated(),
                book.people().size(),
                gs,
                list);
    }

    /** Simulation ou import des contacts choisis (EX-CTC-003, 004). */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AppContactImportService.Report importContacts(Long connectionId, ImportRequest r) {
        IntegrationConnection c = mine(connectionId);
        access.require(
                c.getOrgId(), CurrentUser.email().orElse(null), c.getProvider(), c.getProduct());
        List<String> ids = r.ids() == null ? List.of() : r.ids();
        List<String> follow = r.follow() == null ? List.of() : r.follow();
        if (ids.isEmpty() && follow.isEmpty()) {
            throw new IllegalArgumentException("Choisissez au moins un contact ou un groupe.");
        }
        Map<String, AppContactImportService.Mode> modes = new HashMap<>();
        if (r.modes() != null) {
            r.modes()
                    .forEach(
                            (id, mode) -> {
                                try {
                                    modes.put(
                                            id,
                                            AppContactImportService.Mode.valueOf(
                                                    mode.trim().toUpperCase(Locale.ROOT)));
                                } catch (RuntimeException e) {
                                    throw new IllegalArgumentException(
                                            "Choix inconnu pour un doublon : "
                                                    + ContactValues.cut(String.valueOf(mode), 20));
                                }
                            });
        }
        ContactsConnector.Book book = read(c);
        return importer.run(c, book, ids, follow, modes, !Boolean.TRUE.equals(r.simulate()), me());
    }

    /** Écarte des contacts proposés dans les groupes suivis : ils ne reviennent plus. */
    @Transactional
    public int dismiss(Long connectionId, List<String> ids) {
        IntegrationConnection c = mine(connectionId);
        List<Long> followed =
                groups.findByConnectionIdOrderByIdAsc(c.getId()).stream()
                        .map(ContactGroupFollow::getId)
                        .toList();
        if (followed.isEmpty() || ids == null || ids.isEmpty()) return 0;
        int n = 0;
        for (ContactGroupMember m : members.findByGroupIdInAndExternalIdIn(followed, ids)) {
            if (m.getState() == ContactGroupMember.State.PROPOSED) {
                m.setState(ContactGroupMember.State.DISMISSED);
                members.save(m);
                n++;
            }
        }
        return n;
    }

    /** Groupes suivis du membre, avec le nombre de contacts proposés. */
    @Transactional(readOnly = true)
    public List<FollowedGroup> followedGroups() {
        List<FollowedGroup> out = new ArrayList<>();
        for (IntegrationConnection c : connections.findByOrgIdAndUserIdOrderByIdAsc(org(), me())) {
            if (c.getProduct() != IntegrationProduct.CONTACTS
                    || c.getStatus() == ConnectionStatus.DECONNECTEE) continue;
            List<ContactGroupFollow> fs = groups.findByConnectionIdOrderByIdAsc(c.getId());
            if (fs.isEmpty()) continue;
            Map<Long, Integer> pending = new HashMap<>();
            members.findByGroupIdIn(fs.stream().map(ContactGroupFollow::getId).toList()).stream()
                    .filter(m -> m.getState() == ContactGroupMember.State.PROPOSED)
                    .forEach(m -> pending.merge(m.getGroupId(), 1, Integer::sum));
            for (ContactGroupFollow f : fs) {
                out.add(
                        new FollowedGroup(
                                f.getId(),
                                c.getId(),
                                IntegrationApps.label(c.getProvider(), c.getProduct()),
                                f.getName(),
                                pending.getOrDefault(f.getId(), 0)));
            }
        }
        return out;
    }

    /** Ne plus suivre un groupe ; les contacts déjà importés restent et restent à jour. */
    @Transactional
    public void unfollow(Long followId) {
        ContactGroupFollow f =
                groups.findById(followId)
                        .filter(x -> org().equals(x.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Groupe introuvable."));
        mine(f.getConnectionId());
        groups.delete(f);
    }

    /** Dossier pour un contact, sa personne principale dès le départ (EX-CTC-005). */
    @Transactional
    public DossierCreated createDossier(DossierRequest r) {
        if (r == null || r.contactId() == null || r.kind() == null) {
            throw new IllegalArgumentException("Choisissez le contact et le type de dossier.");
        }
        ContactEntity c =
                contacts.findById(r.contactId())
                        .filter(x -> org().equals(x.getOrgId()))
                        .filter(x -> x.getArchivedAt() == null)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Contact introuvable."));
        DossierCreateRequest req = new DossierCreateRequest();
        req.setLeadName(c.getDisplayName());
        req.setLeadPhone(c.getPhone());
        req.setLeadEmail(c.getEmail());
        req.setLeadSource(sourceLabel(c.getSource()));
        req.setSource(DossierSource.UNKNOWN);
        req.setCaseType(r.kind().caseType);
        Long id = dossiers.create(req).getId();
        people.chooseContact(id, c.getId());
        return new DossierCreated(id, c.getId(), r.kind().caseType);
    }

    // ── interne ───────────────────────────────────────────────────────────────

    /** Contacts arrivés dans un groupe suivi, pas encore importés ni écartés. */
    private Set<String> proposed(List<ContactGroupFollow> followed, Set<String> imported) {
        if (followed.isEmpty()) return Set.of();
        return members
                .findByGroupIdIn(followed.stream().map(ContactGroupFollow::getId).toList())
                .stream()
                .filter(m -> m.getState() == ContactGroupMember.State.PROPOSED)
                .map(ContactGroupMember::getExternalId)
                .filter(id -> !imported.contains(id))
                .collect(Collectors.toSet());
    }

    ContactsConnector.Book read(IntegrationConnection c) {
        ContactsConnector connector =
                connectors
                        .find(c.getProvider(), IntegrationProduct.CONTACTS)
                        .filter(x -> x instanceof ContactsConnector && x.configured())
                        .map(x -> (ContactsConnector) x)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.CONFLICT,
                                                "PROVIDER_NOT_CONFIGURED: l'import des contacts"
                                                        + " n'est pas ouvert."));
        return tokens.call(c, connector::book)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        c.getStatus() == ConnectionStatus.A_RECONNECTER
                                                ? "CONTACTS_RECONNECT: l'accès a été retiré chez "
                                                        + IntegrationApps.providerLabel(
                                                                c.getProvider())
                                                        + ", reconnectez le compte."
                                                : "CONTACTS_UNAVAILABLE: "
                                                        + IntegrationApps.providerLabel(
                                                                c.getProvider())
                                                        + " ne répond pas, réessayez dans un"
                                                        + " moment."));
    }

    /** Connexion de contacts du membre connecté ; 404 pour toute autre. */
    IntegrationConnection mine(Long id) {
        String orgId = org();
        String me = me();
        return connections
                .findById(id)
                .filter(c -> orgId.equals(c.getOrgId()))
                .filter(c -> c.getProduct() == IntegrationProduct.CONTACTS)
                .filter(c -> c.getScopeLevel() == ScopeLevel.USER && me.equals(c.getUserId()))
                .filter(c -> c.getStatus() != ConnectionStatus.DECONNECTEE)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Connexion introuvable."));
    }

    static String sourceLabel(String source) {
        if ("GOOGLE_CONTACTS".equals(source)) return "Contacts Google";
        if ("MICROSOFT_CONTACTS".equals(source)) return "Contacts Outlook";
        return "Contact";
    }

    private static String fold(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String org() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null || orgId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Agence absente.");
        }
        return orgId;
    }

    private static String me() {
        return CurrentUser.id()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
}
