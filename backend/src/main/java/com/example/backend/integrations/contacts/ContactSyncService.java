package com.example.backend.integrations.contacts;

import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationApps;
import com.example.backend.integrations.connections.IntegrationCloseHook;
import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.integrations.connections.IntegrationConnectionChanged;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.IntegrationConnectors;
import com.example.backend.integrations.connections.IntegrationProduct;
import com.example.backend.integrations.connections.IntegrationTokenService;
import com.example.backend.mandate.OrgScope;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.service.NotificationService;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Suivi des contacts importés chez l'éditeur (SF-18) : à chaque passage, le carnet du membre est
 * relu ; un téléphone ou un e-mail changé chez l'éditeur met à jour la fiche Atlas, sauf si ce
 * champ a été modifié dans Atlas depuis (EX-CTC-007) ; un contact supprimé chez l'éditeur reste
 * dans Atlas et n'est plus mis à jour (EX-CTC-008) ; un nouveau venu dans un groupe suivi est
 * proposé, jamais importé, avec au plus un avis par jour (EX-CTC-006). Une valeur vide chez
 * l'éditeur n'efface jamais la fiche.
 *
 * <p>À la déconnexion (R-CTC-03), les contacts restent à l'agence. « Les effacer aussi »
 * (EX-INT-010) archive les fiches que ce compte a créées et qui n'ont aucun dossier actif ; les
 * groupes suivis et les liens partent avec la connexion.
 */
@Service
public class ContactSyncService implements IntegrationCloseHook {

    private static final Logger log = LoggerFactory.getLogger(ContactSyncService.class);
    static final String IMPORT_PATH = "/pro/contacts/import";

    /** Ce qu'un passage a fait, pour les tests et le journal. */
    public record Result(int updated, int keptAtlasValue, int removed, int proposed) {}

    private final IntegrationConnectionRepository connections;
    private final IntegrationConnectors connectors;
    private final IntegrationTokenService tokens;
    private final ContactLinkRepository links;
    private final ContactGroupFollowRepository groups;
    private final ContactGroupMemberRepository members;
    private final ContactRepository contacts;
    private final NotificationService notifications;
    private final JdbcTemplate jdbc;
    private final OrgScope orgScope;
    private final TransactionTemplate newTransaction;

    public ContactSyncService(
            IntegrationConnectionRepository connections,
            IntegrationConnectors connectors,
            IntegrationTokenService tokens,
            ContactLinkRepository links,
            ContactGroupFollowRepository groups,
            ContactGroupMemberRepository members,
            ContactRepository contacts,
            NotificationService notifications,
            JdbcTemplate jdbc,
            OrgScope orgScope,
            PlatformTransactionManager transactionManager) {
        this.connections = connections;
        this.connectors = connectors;
        this.tokens = tokens;
        this.links = links;
        this.groups = groups;
        this.members = members;
        this.contacts = contacts;
        this.notifications = notifications;
        this.jdbc = jdbc;
        this.orgScope = orgScope;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(Propagation.REQUIRES_NEW.value());
    }

    @Override
    public IntegrationProduct product() {
        return IntegrationProduct.CONTACTS;
    }

    /** Juste après la connexion, ou quand le membre demande « Synchroniser ». */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onConnectionChanged(IntegrationConnectionChanged e) {
        if (e.product() != IntegrationProduct.CONTACTS
                || e.change() == IntegrationConnectionChanged.Change.DISCONNECTED) {
            return;
        }
        try {
            newTransaction.executeWithoutResult(
                    s -> orgScope.run(e.orgId(), () -> syncById(e.connectionId())));
        } catch (RuntimeException ex) {
            log.warn("Contacts {} non synchronisés : {}", e.connectionId(), ex.getMessage());
        }
    }

    @Transactional
    public Optional<Result> syncById(Long connectionId) {
        return connections
                .findById(connectionId)
                .filter(c -> c.getProduct() == IntegrationProduct.CONTACTS)
                .filter(c -> c.getStatus().syncs())
                .flatMap(this::sync);
    }

    private Optional<Result> sync(IntegrationConnection c) {
        Optional<ContactsConnector> connector =
                connectors
                        .find(c.getProvider(), IntegrationProduct.CONTACTS)
                        .filter(x -> x instanceof ContactsConnector && x.configured())
                        .map(x -> (ContactsConnector) x);
        if (connector.isEmpty()) {
            return Optional.empty();
        }
        Optional<ContactsConnector.Book> read = tokens.call(c, connector.get()::book);
        if (read.isEmpty()) {
            return Optional.empty();
        }
        ContactsConnector.Book book = read.get();
        Map<String, ContactsConnector.Person> byId = new HashMap<>();
        book.people().forEach(p -> byId.putIfAbsent(p.id(), p));
        LocalDateTime now = LocalDateTime.now();
        int updated = 0;
        int kept = 0;
        int removed = 0;
        Set<String> linked = new HashSet<>();
        for (ContactLink l : links.findByConnectionIdOrderByIdAsc(c.getId())) {
            linked.add(l.getExternalId());
            ContactsConnector.Person p = byId.get(l.getExternalId());
            if (p == null) {
                // Absent d'un carnet tronqué : on ne conclut rien.
                if (l.getRemovedAt() == null && !book.truncated()) {
                    l.removed(now);
                    links.save(l);
                    removed++;
                }
                continue;
            }
            ContactEntity contact = contacts.findById(l.getContactId()).orElse(null);
            String phone = ContactValues.phone(p);
            String email = ContactValues.email(p);
            if (contact == null || contact.getArchivedAt() != null) {
                l.synced(phone, email, time(p));
                links.save(l);
                continue;
            }
            boolean changed = false;
            if (!Objects.equals(phone, l.getSyncedPhone())) {
                if (phone != null && same(contact.getPhone(), l.getSyncedPhone())) {
                    contact.setPhone(phone);
                    changed = true;
                } else if (phone != null) {
                    kept++;
                }
            }
            if (!Objects.equals(email, l.getSyncedEmail())) {
                if (email != null && same(contact.getEmail(), l.getSyncedEmail())) {
                    contact.setEmail(email);
                    changed = true;
                } else if (email != null) {
                    kept++;
                }
            }
            if (changed) {
                contacts.save(contact);
                updated++;
            }
            l.synced(phone, email, time(p));
            links.save(l);
        }
        int proposed = propose(c, book, linked, now);
        return Optional.of(new Result(updated, kept, removed, proposed));
    }

    /**
     * Nouveaux venus des groupes suivis : notés « proposés » ; le membre est prévenu, au plus une
     * fois par jour.
     */
    private int propose(
            IntegrationConnection c,
            ContactsConnector.Book book,
            Set<String> linked,
            LocalDateTime now) {
        List<ContactGroupFollow> followed = groups.findByConnectionIdOrderByIdAsc(c.getId());
        if (followed.isEmpty()) {
            return 0;
        }
        Map<Long, Set<String>> known = new HashMap<>();
        members.findByGroupIdIn(followed.stream().map(ContactGroupFollow::getId).toList())
                .forEach(
                        m ->
                                known.computeIfAbsent(m.getGroupId(), k -> new HashSet<>())
                                        .add(m.getExternalId()));
        Map<String, String> names = new HashMap<>();
        book.groups().forEach(g -> names.put(g.id(), g.name()));
        int fresh = 0;
        for (ContactGroupFollow f : followed) {
            Set<String> seen = known.computeIfAbsent(f.getId(), k -> new HashSet<>());
            String name = names.get(f.getExternalId());
            if (name != null && !name.equals(f.getName())) {
                f.setName(ContactValues.cut(name, 255));
                groups.save(f);
            }
            for (ContactsConnector.Person p : book.people()) {
                if (!p.groups().contains(f.getExternalId()) || !seen.add(p.id())) continue;
                // Déjà importé par ailleurs : rien à proposer.
                ContactGroupMember.State state =
                        linked.contains(p.id()) || !ContactValues.hasDetails(p)
                                ? ContactGroupMember.State.SEEN
                                : ContactGroupMember.State.PROPOSED;
                members.save(new ContactGroupMember(c.getOrgId(), f.getId(), p.id(), state));
                if (state == ContactGroupMember.State.PROPOSED) fresh++;
            }
        }
        boolean notifiedToday =
                followed.stream()
                        .anyMatch(
                                f ->
                                        f.getLastNotifiedAt() != null
                                                && f.getLastNotifiedAt()
                                                        .isAfter(now.minusHours(24)));
        if (fresh > 0 && !notifiedToday && c.getUserId() != null) {
            String app = IntegrationApps.label(c.getProvider(), c.getProduct());
            notifications.createInAppNotification(
                    c.getOrgId(),
                    null,
                    c.getUserId(),
                    fresh == 1
                            ? "Un nouveau contact dans vos groupes suivis"
                            : fresh + " nouveaux contacts dans vos groupes suivis",
                    "Ajoutés dans "
                            + app
                            + " : ils vous sont proposés à l'import, rien n'a été importé.",
                    IMPORT_PATH + "?connexion=" + c.getId());
            for (ContactGroupFollow f : followed) {
                f.setLastNotifiedAt(now);
                groups.save(f);
            }
        }
        return fresh;
    }

    /**
     * Avant la fermeture d'une connexion de contacts. Par défaut tout reste (R-CTC-03) ; avec
     * {@code purge}, les fiches créées par ce compte et sans dossier actif sont archivées.
     */
    @Override
    public void beforeClose(IntegrationConnection connection, boolean purge) {
        if (!purge) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        int archived = 0;
        for (ContactLink l : links.findByConnectionIdOrderByIdAsc(connection.getId())) {
            if (!l.isCreatedContact()) continue;
            ContactEntity c = contacts.findById(l.getContactId()).orElse(null);
            if (c == null || c.getArchivedAt() != null) continue;
            contacts.flush();
            Integer used =
                    jdbc.queryForObject(
                            "SELECT COUNT(*) FROM dossier WHERE org_id = ? AND contact_id = ? AND"
                                    + " archived_at IS NULL",
                            Integer.class,
                            c.getOrgId(),
                            c.getId());
            Integer lead =
                    jdbc.queryForObject(
                            "SELECT COUNT(*) FROM lead l JOIN dossier d ON d.lead_id = l.id WHERE"
                                    + " l.org_id = ? AND l.contact_id = ? AND d.archived_at IS NULL",
                            Integer.class,
                            c.getOrgId(),
                            c.getId());
            Integer party =
                    jdbc.queryForObject(
                            "SELECT COUNT(*) FROM partie_prenante WHERE org_id = ? AND contact_id"
                                    + " = ? AND ended_at IS NULL",
                            Integer.class,
                            c.getOrgId(),
                            c.getId());
            if (n(used) + n(lead) + n(party) > 0) continue;
            c.setArchivedAt(now);
            contacts.save(c);
            archived++;
        }
        links.deleteAll(links.findByConnectionIdOrderByIdAsc(connection.getId()));
        groups.deleteAll(groups.findByConnectionIdOrderByIdAsc(connection.getId()));
        log.info(
                "Contacts {} fermés avec effacement : {} fiches archivées",
                connection.getId(),
                archived);
    }

    /** Connexions de contacts qui synchronisent. */
    List<IntegrationConnection> live() {
        return connections.findByProductAndStatusIn(
                IntegrationProduct.CONTACTS,
                java.util.EnumSet.of(
                        ConnectionStatus.CONNECTEE,
                        ConnectionStatus.INCOMPLETE,
                        ConnectionStatus.EN_ERREUR));
    }

    private static int n(Integer v) {
        return v == null ? 0 : v;
    }

    private static boolean same(String atlas, String synced) {
        if (atlas == null || atlas.isBlank()) return synced == null || synced.isBlank();
        return synced != null && atlas.strip().equalsIgnoreCase(synced.strip());
    }

    private static LocalDateTime time(ContactsConnector.Person p) {
        return p.updatedAt() == null
                ? null
                : LocalDateTime.ofInstant(p.updatedAt(), ZoneId.systemDefault());
    }
}
