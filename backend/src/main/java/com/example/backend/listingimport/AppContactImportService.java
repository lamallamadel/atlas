package com.example.backend.listingimport;

import com.example.backend.entity.ImportJobEntity;
import com.example.backend.integrations.connections.IntegrationApps;
import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.integrations.connections.IntegrationProvider;
import com.example.backend.integrations.contacts.ContactGroupFollow;
import com.example.backend.integrations.contacts.ContactGroupFollowRepository;
import com.example.backend.integrations.contacts.ContactGroupMember;
import com.example.backend.integrations.contacts.ContactGroupMemberRepository;
import com.example.backend.integrations.contacts.ContactLink;
import com.example.backend.integrations.contacts.ContactLinkRepository;
import com.example.backend.integrations.contacts.ContactValues;
import com.example.backend.integrations.contacts.ContactsConnector;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.security.DossierScope;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Import des contacts choisis dans un carnet Google ou Outlook (SF-18, EX-CTC-003, 004, 009). Mêmes
 * règles que l'import de contacts d'un fichier (SF-31, SF-03) : téléphone au format international
 * puis e-mail pour reconnaître une personne déjà connue, une cellule vide n'efface rien, une trace
 * d'import qui s'annule pendant 14 jours. Deux différences, voulues par la spec : une personne
 * connue sous un autre nom n'est pas créée une deuxième fois (l'agent choisit de compléter la
 * fiche, de l'ignorer ou de créer quand même), et aucun accord n'est noté (« Non renseigné »,
 * R-CTC-04). Chaque contact créé ou complété est suivi chez l'éditeur ({@link ContactLink}).
 */
@Service
public class AppContactImportService {

    /** Au plus ce nombre de contacts par appel ; l'écran envoie le reste en plusieurs fois. */
    public static final int MAX_PER_CALL = 2_000;

    /** Choix de l'agent pour une personne déjà connue (« L'agent choisit »). */
    public enum Mode {
        COMPLETE,
        IGNORE,
        CREATE
    }

    /** Sort d'un contact. {@code HIDDEN} : déjà dans l'agence, sur une fiche qu'il ne voit pas. */
    public enum Outcome {
        CREATED,
        COMPLETED,
        IGNORED,
        ALREADY_IMPORTED,
        NO_DETAILS,
        HIDDEN
    }

    public record Match(Long id, String name, boolean sameName) {}

    public record Line(
            String id,
            String name,
            String phone,
            String email,
            Outcome outcome,
            String reason,
            Match match,
            Long contactId) {}

    public record Report(
            boolean simulated,
            int created,
            int completed,
            int ignored,
            int alreadyImported,
            int withoutDetails,
            List<Line> lines,
            List<String> followedGroups,
            Long importJobId) {}

    private final ContactRepository contacts;
    private final ContactLinkRepository links;
    private final ContactGroupFollowRepository groups;
    private final ContactGroupMemberRepository members;
    private final ImportJobs jobs;
    private final GuidedImport guided;
    private final JdbcTemplate jdbc;

    public AppContactImportService(
            ContactRepository contacts,
            ContactLinkRepository links,
            ContactGroupFollowRepository groups,
            ContactGroupMemberRepository members,
            ImportJobs jobs,
            GuidedImport guided,
            JdbcTemplate jdbc) {
        this.contacts = contacts;
        this.links = links;
        this.groups = groups;
        this.members = members;
        this.jobs = jobs;
        this.guided = guided;
        this.jdbc = jdbc;
    }

    /** Source notée sur une fiche créée par l'import. */
    public static String source(IntegrationProvider provider) {
        return provider == IntegrationProvider.GOOGLE ? "GOOGLE_CONTACTS" : "MICROSOFT_CONTACTS";
    }

    /**
     * Simule ({@code apply} faux, rien n'est écrit) ou importe les contacts {@code ids} du carnet,
     * et suit les groupes {@code follow}. Un identifiant absent du carnet est ignoré.
     */
    @Transactional
    public Report run(
            IntegrationConnection connection,
            ContactsConnector.Book book,
            List<String> ids,
            List<String> follow,
            Map<String, Mode> modes,
            boolean apply,
            String me) {
        String orgId = connection.getOrgId();
        Map<String, ContactsConnector.Person> byId = new LinkedHashMap<>();
        book.people().forEach(p -> byId.putIfAbsent(p.id(), p));
        List<ContactsConnector.Person> chosen =
                ids.stream().distinct().map(byId::get).filter(p -> p != null).toList();
        if (chosen.size() > MAX_PER_CALL) {
            throw new IllegalArgumentException(
                    "Au plus " + MAX_PER_CALL + " contacts à la fois : l'écran envoie la suite.");
        }
        Map<String, ContactLink> linked = new HashMap<>();
        if (!chosen.isEmpty()) {
            links.findByConnectionIdAndExternalIdIn(
                            connection.getId(), chosen.stream().map(p -> p.id()).toList())
                    .forEach(l -> linked.put(l.getExternalId(), l));
        }
        String filename =
                ContactValues.cut(
                        IntegrationApps.label(connection.getProvider(), connection.getProduct())
                                + " · "
                                + (connection.getAccountLabel() == null
                                        ? ""
                                        : connection.getAccountLabel()),
                        255);
        List<List<String>> rows = new ArrayList<>();
        for (ContactsConnector.Person p : chosen) {
            rows.add(
                    Stream.of(ContactValues.name(p), ContactValues.phone(p), ContactValues.email(p))
                            .map(v -> v == null ? "" : v)
                            .toList());
        }
        ImportTable table = new ImportTable(List.of("Nom", "Téléphone", "E-mail"), rows, 1);
        ImportRun run = new ImportRun(ContactImportService.KIND, filename, table, apply, null);
        ImportJobEntity job =
                apply && !chosen.isEmpty()
                        ? jobs.start(orgId, ContactImportService.KIND, filename, null)
                        : null;
        boolean restricted = DossierScope.isRestricted();

        List<Line> lines = new ArrayList<>();
        Map<String, String> seen = new HashMap<>(); // téléphone ou e-mail → nom vu plus haut
        int already = 0;
        int noDetails = 0;
        for (int i = 0; i < chosen.size(); i++) {
            ContactsConnector.Person p = chosen.get(i);
            int row = i + 1;
            String name = ContactValues.name(p);
            String phone = ContactValues.phone(p);
            String email = ContactValues.email(p);
            ContactLink link = linked.get(p.id());
            if (link != null && link.getRemovedAt() == null && active(link.getContactId())) {
                already++;
                lines.add(
                        new Line(
                                p.id(),
                                name,
                                phone,
                                email,
                                Outcome.ALREADY_IMPORTED,
                                "Déjà importé.",
                                null,
                                link.getContactId()));
                run.line(row, ImportOutcome.IGNORED, "Déjà importé.");
                continue;
            }
            if (phone == null && email == null) {
                noDetails++;
                String why = "Ni téléphone ni e-mail : pas importé.";
                lines.add(new Line(p.id(), name, null, null, Outcome.NO_DETAILS, why, null, null));
                run.line(row, ImportOutcome.IGNORED, why);
                continue;
            }
            String twin =
                    Stream.of(phone, email)
                            .filter(v -> v != null)
                            .map(seen::get)
                            .filter(v -> v != null)
                            .findFirst()
                            .orElse(null);
            if (twin != null) {
                String why = "Mêmes coordonnées que « " + twin + " », plus haut dans la liste.";
                lines.add(new Line(p.id(), name, phone, email, Outcome.IGNORED, why, null, null));
                run.line(row, ImportOutcome.IGNORED, why);
                continue;
            }
            Stream.of(phone, email).filter(v -> v != null).forEach(v -> seen.put(v, name));

            List<ContactEntity> known =
                    contacts
                            .findMatching(
                                    orgId,
                                    phone == null
                                            ? List.of("-")
                                            : com.example.backend.people.PhoneNumbers.variants(
                                                    phone),
                                    email == null ? "-" : email)
                            .stream()
                            .filter(c -> !c.isConfidential())
                            .toList();
            String key = ListingImportField.normalize(name);
            ContactEntity match =
                    known.stream()
                            .filter(
                                    c ->
                                            key.equals(
                                                    ListingImportField.normalize(
                                                            c.getDisplayName())))
                            .findFirst()
                            .orElse(known.isEmpty() ? null : known.get(0));
            if (match == null && restricted && existsInAgency(orgId, phone, email)) {
                // Fiche d'un collègue que l'agent ne voit pas : ni nom montré, ni doublon créé.
                String why =
                        "Déjà dans l'agence, sur une fiche que vous ne voyez pas : rien n'est créé.";
                lines.add(new Line(p.id(), name, phone, email, Outcome.HIDDEN, why, null, null));
                run.line(row, ImportOutcome.IGNORED, why);
                continue;
            }
            Mode mode = modes.getOrDefault(p.id(), Mode.COMPLETE);
            if (match == null || mode == Mode.CREATE) {
                Long id = null;
                if (apply) {
                    ContactEntity c = new ContactEntity();
                    c.setOrgId(orgId);
                    c.setDisplayName(name);
                    c.setFirstName(ContactValues.cut(p.firstName(), 120));
                    c.setLastName(ContactValues.cut(p.lastName(), 120));
                    c.setPhone(phone);
                    c.setEmail(email);
                    c.setImportJobId(job.getId());
                    c.setSource(source(connection.getProvider()));
                    id = contacts.save(c).getId();
                    guided.record(job, ImportJobRecordEntity.Type.CONTACT, id);
                    follow(link, connection, p, id, true, phone, email);
                }
                Match m =
                        match == null
                                ? null
                                : new Match(
                                        match.getId(),
                                        match.getDisplayName(),
                                        key.equals(
                                                ListingImportField.normalize(
                                                        match.getDisplayName())));
                String why =
                        match == null ? "Nouveau contact." : "Nouveau contact, à votre demande.";
                lines.add(new Line(p.id(), name, phone, email, Outcome.CREATED, why, m, id));
                run.line(row, ImportOutcome.CREATED, why);
                continue;
            }
            Match m =
                    new Match(
                            match.getId(),
                            match.getDisplayName(),
                            key.equals(ListingImportField.normalize(match.getDisplayName())));
            if (mode == Mode.IGNORE) {
                String why = "Déjà connu (« " + match.getDisplayName() + " ») : ignoré.";
                lines.add(new Line(p.id(), name, phone, email, Outcome.IGNORED, why, m, null));
                run.line(row, ImportOutcome.IGNORED, why);
                continue;
            }
            List<String> added = new ArrayList<>();
            if (blank(match.getPhone()) && phone != null) added.add("téléphone");
            if (blank(match.getEmail()) && email != null) added.add("e-mail");
            if (blank(match.getFirstName()) && !blank(p.firstName())) added.add("prénom");
            if (blank(match.getLastName()) && !blank(p.lastName())) added.add("nom de famille");
            if (apply) {
                if (added.contains("téléphone")) match.setPhone(phone);
                if (added.contains("e-mail")) match.setEmail(email);
                if (added.contains("prénom"))
                    match.setFirstName(ContactValues.cut(p.firstName(), 120));
                if (added.contains("nom de famille"))
                    match.setLastName(ContactValues.cut(p.lastName(), 120));
                if (!added.isEmpty()) contacts.save(match);
                follow(link, connection, p, match.getId(), false, phone, email);
            }
            String why =
                    "Fiche « "
                            + match.getDisplayName()
                            + " » "
                            + (added.isEmpty()
                                    ? "déjà à jour : suivie chez l'éditeur."
                                    : "complétée : " + String.join(", ", added) + ".");
            lines.add(
                    new Line(p.id(), name, phone, email, Outcome.COMPLETED, why, m, match.getId()));
            run.line(row, ImportOutcome.COMPLETED, why);
        }
        List<String> followed = new ArrayList<>();
        if (apply) {
            followed = followGroups(connection, book, follow, me);
            markImported(connection, chosen.stream().map(p -> p.id()).toList());
        }
        if (job != null) {
            jobs.finish(job, run);
        }
        return new Report(
                !apply,
                count(lines, Outcome.CREATED),
                count(lines, Outcome.COMPLETED),
                count(lines, Outcome.IGNORED) + count(lines, Outcome.HIDDEN),
                already,
                noDetails,
                lines,
                followed,
                job == null ? null : job.getId());
    }

    /** Le contact est suivi chez l'éditeur pour ce compte (EX-CTC-007). */
    private void follow(
            ContactLink existing,
            IntegrationConnection c,
            ContactsConnector.Person p,
            Long contactId,
            boolean created,
            String phone,
            String email) {
        if (existing != null) {
            // Lien d'un contact supprimé chez l'éditeur ou archivé : il repart sur la fiche
            // choisie.
            links.delete(existing);
            links.flush();
        }
        ContactLink l = new ContactLink(c.getOrgId(), c.getId(), p.id(), contactId, created);
        l.synced(
                phone,
                email,
                p.updatedAt() == null
                        ? null
                        : LocalDateTime.ofInstant(p.updatedAt(), ZoneId.systemDefault()));
        links.save(l);
    }

    /**
     * Les groupes cochés deviennent suivis : leurs membres d'aujourd'hui sont notés comme vus,
     * seuls les suivants seront proposés (EX-CTC-006).
     */
    private List<String> followGroups(
            IntegrationConnection c, ContactsConnector.Book book, List<String> follow, String me) {
        List<String> names = new ArrayList<>();
        Set<String> wanted = new HashSet<>(follow);
        for (ContactsConnector.Group g : book.groups()) {
            if (!wanted.contains(g.id())) continue;
            ContactGroupFollow f =
                    groups.findByConnectionIdAndExternalId(c.getId(), g.id())
                            .orElseGet(
                                    () ->
                                            groups.save(
                                                    new ContactGroupFollow(
                                                            c.getOrgId(),
                                                            c.getId(),
                                                            g.id(),
                                                            ContactValues.cut(g.name(), 255),
                                                            me)));
            Set<String> known = new HashSet<>();
            members.findByGroupIdIn(List.of(f.getId())).forEach(m -> known.add(m.getExternalId()));
            for (ContactsConnector.Person p : book.people()) {
                if (p.groups().contains(g.id()) && known.add(p.id())) {
                    members.save(
                            new ContactGroupMember(
                                    c.getOrgId(),
                                    f.getId(),
                                    p.id(),
                                    ContactGroupMember.State.SEEN));
                }
            }
            names.add(g.name());
        }
        return names;
    }

    /** Un contact proposé dans un groupe suivi, puis importé, n'est plus proposé. */
    private void markImported(IntegrationConnection c, List<String> ids) {
        List<Long> followed =
                groups.findByConnectionIdOrderByIdAsc(c.getId()).stream()
                        .map(ContactGroupFollow::getId)
                        .toList();
        if (followed.isEmpty() || ids.isEmpty()) return;
        for (ContactGroupMember m : members.findByGroupIdInAndExternalIdIn(followed, ids)) {
            if (m.getState() == ContactGroupMember.State.PROPOSED) {
                m.setState(ContactGroupMember.State.SEEN);
                members.save(m);
            }
        }
    }

    private boolean active(Long contactId) {
        return contacts.findById(contactId).map(c -> c.getArchivedAt() == null).orElse(false);
    }

    /** Même téléphone ou même e-mail dans l'agence, toutes fiches comprises (SQL explicite). */
    private boolean existsInAgency(String orgId, String phone, String email) {
        List<String> phones =
                phone == null ? List.of() : com.example.backend.people.PhoneNumbers.variants(phone);
        StringBuilder sql =
                new StringBuilder(
                        "SELECT COUNT(*) FROM contact WHERE org_id = ? AND archived_at IS NULL AND (");
        List<Object> args = new ArrayList<>(List.of(orgId));
        List<String> parts = new ArrayList<>();
        if (!phones.isEmpty()) {
            parts.add(
                    "phone IN (" + String.join(",", phones.stream().map(x -> "?").toList()) + ")");
            args.addAll(phones);
        }
        if (email != null) {
            parts.add("LOWER(TRIM(email)) = ?");
            args.add(email.toLowerCase(Locale.ROOT));
        }
        if (parts.isEmpty()) return false;
        sql.append(String.join(" OR ", parts)).append(")");
        contacts.flush();
        Integer n = jdbc.queryForObject(sql.toString(), Integer.class, args.toArray());
        return n != null && n > 0;
    }

    private static int count(List<Line> lines, Outcome o) {
        return (int) lines.stream().filter(l -> l.outcome() == o).count();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
