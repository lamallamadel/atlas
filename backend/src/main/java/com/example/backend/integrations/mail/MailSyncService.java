package com.example.backend.integrations.mail;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.MessageEntity;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationCloseHook;
import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.integrations.connections.IntegrationConnectionChanged;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.IntegrationConnectors;
import com.example.backend.integrations.connections.IntegrationProduct;
import com.example.backend.integrations.connections.IntegrationTokenService;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MessageRepository;
import com.example.backend.service.NotificationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lecture des boîtes reliées (SF-17 lot 1). À la connexion, les 90 derniers jours sont lus par
 * passages de 100 e-mails (EX-MEL-002, lecture étalée pour les limites de l'éditeur), puis les
 * nouveaux e-mails toutes les 5 minutes. Pour chaque e-mail, seuls les en-têtes sont lus ; le
 * contenu n'est demandé, et gardé, que pour un e-mail rattaché à un dossier (R-MEL-01) :
 *
 * <ul>
 *   <li>un e-mail où figure une adresse ou un domaine privé du membre, un brouillon, un spam ou un
 *       e-mail marqué confidentiel chez l'éditeur n'est jamais rattaché (R-MEL-02) ;
 *   <li>une conversation déjà rattachée suit son ou ses dossiers (R-MEL-04, EX-MEL-004), même si le
 *       correspondant n'est pas connu (réponse à un e-mail rattaché, EX-MEL-005) ;
 *   <li>sinon l'e-mail va à chaque dossier ouvert de l'agence dont le client ou une partie prenante
 *       a l'adresse d'un correspondant (EX-MEL-003, 004, R-MEL-06) ;
 *   <li>un e-mail retiré d'un dossier par un membre n'y revient pas (EX-MEL-006).
 * </ul>
 *
 * Rien n'est écrit chez l'éditeur (R-MEL-03).
 */
@Service
public class MailSyncService implements IntegrationCloseHook {

    private static final Logger log = LoggerFactory.getLogger(MailSyncService.class);

    static final int INITIAL_DAYS = 90;
    static final int PER_BATCH = 100;
    static final String INITIAL = "INITIAL";
    static final String LIVE = "LIVE";
    private static final List<DossierStatus> CLOSED =
            List.of(DossierStatus.WON, DossierStatus.LOST);

    /** Ce qu'un passage a fait, pour les tests et le journal. */
    public record Result(int read, int kept, int privateSkipped) {}

    /** Avancement de la lecture d'une boîte ; {@code percent} nul quand l'éditeur ne le dit pas. */
    public record Progress(String phase, Integer percent, int read) {}

    private final IntegrationConnectionRepository connections;
    private final IntegrationConnectors connectors;
    private final IntegrationTokenService tokens;
    private final DossierRepository dossiers;
    private final MessageRepository messages;
    private final MailPrivateSenders privateSenders;
    private final NotificationService notifications;
    private final JdbcTemplate jdbc;
    private final OrgScope orgScope;
    private final TransactionTemplate newTransaction;
    private final int batchesPerRun;

    public MailSyncService(
            IntegrationConnectionRepository connections,
            IntegrationConnectors connectors,
            IntegrationTokenService tokens,
            DossierRepository dossiers,
            MessageRepository messages,
            MailPrivateSenders privateSenders,
            NotificationService notifications,
            JdbcTemplate jdbc,
            OrgScope orgScope,
            PlatformTransactionManager transactionManager,
            @Value("${atlas.mail.initial-batches-per-run:5}") int batchesPerRun) {
        this.connections = connections;
        this.connectors = connectors;
        this.tokens = tokens;
        this.dossiers = dossiers;
        this.messages = messages;
        this.privateSenders = privateSenders;
        this.notifications = notifications;
        this.jdbc = jdbc;
        this.orgScope = orgScope;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(Propagation.REQUIRES_NEW.value());
        this.batchesPerRun = Math.max(1, batchesPerRun);
    }

    @Override
    public IntegrationProduct product() {
        return IntegrationProduct.MAIL;
    }

    /** Juste après la connexion, ou quand le membre demande « Synchroniser ». */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onConnectionChanged(IntegrationConnectionChanged e) {
        if (e.product() != IntegrationProduct.MAIL
                || e.change() == IntegrationConnectionChanged.Change.DISCONNECTED) {
            return;
        }
        try {
            newTransaction.executeWithoutResult(
                    s -> orgScope.run(e.orgId(), () -> syncById(e.connectionId())));
        } catch (RuntimeException ex) {
            log.warn("Boîte {} non lue : {}", e.connectionId(), ex.getMessage());
        }
    }

    @Transactional
    public Optional<Result> syncById(Long connectionId) {
        return connections
                .findById(connectionId)
                .filter(c -> c.getProduct() == IntegrationProduct.MAIL)
                .filter(c -> c.getStatus().syncs())
                .filter(c -> c.getUserId() != null)
                .flatMap(this::sync);
    }

    Optional<MailConnector> connector(IntegrationConnection c) {
        return connectors
                .find(c.getProvider(), IntegrationProduct.MAIL)
                .filter(x -> x instanceof MailConnector && x.configured())
                .map(x -> (MailConnector) x);
    }

    private Optional<Result> sync(IntegrationConnection c) {
        Optional<MailConnector> found = connector(c);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        MailConnector connector = found.get();
        // Un seul passage à la fois sur une boîte (synchronisation demandée et relève planifiée).
        jdbc.queryForList(
                "SELECT id FROM integration_connection WHERE id = ? FOR UPDATE", c.getId());
        ObjectNode state = state(c.getSyncCursor());
        if (state == null) {
            Optional<String> live = tokens.call(c, connector::liveCursor);
            if (live.isEmpty()) {
                return Optional.empty();
            }
            state = initialState(Instant.now().minus(Duration.ofDays(INITIAL_DAYS)), live.get());
        }
        Context ctx = context(c);
        int read = 0;
        int kept = 0;
        int privateSkipped = 0;
        for (int i = 0; i < batchesPerRun; i++) {
            boolean initial = INITIAL.equals(state.path("phase").asText());
            Optional<MailConnector.Batch> batch;
            if (initial) {
                Instant since = Instant.ofEpochSecond(state.path("since").asLong());
                String page = text(state, "page");
                batch = tokens.call(c, t -> connector.initial(t, since, page, PER_BATCH));
            } else {
                String live = text(state, "live");
                batch =
                        live == null
                                ? Optional.of(MailConnector.Batch.expiredCursor())
                                : tokens.call(c, t -> connector.changes(t, live, PER_BATCH));
            }
            if (batch.isEmpty()) {
                break; // pause, accès retiré ou panne : l'état de la connexion le dit
            }
            MailConnector.Batch b = batch.get();
            if (b.expired()) {
                // Curseur trop ancien chez l'éditeur : relire depuis la dernière synchronisation.
                Optional<String> live = tokens.call(c, connector::liveCursor);
                if (live.isEmpty()) break;
                Instant from =
                        c.getLastSyncAt() == null
                                ? Instant.now().minus(Duration.ofDays(1))
                                : c.getLastSyncAt()
                                        .atZone(ZoneId.systemDefault())
                                        .toInstant()
                                        .minus(Duration.ofHours(1));
                state = initialState(from, live.get());
                continue;
            }
            Pass pass = process(c, connector, ctx, b.headers(), !initial);
            read += b.headers().size();
            kept += pass.kept;
            privateSkipped += pass.privateSkipped;
            if (initial) {
                state.put("read", state.path("read").asInt() + b.headers().size());
                if (b.estimate() != null && !state.has("estimate")) {
                    state.put("estimate", b.estimate());
                }
                if (b.done()) {
                    ObjectNode next = liveState(text(state, "live"));
                    next.put("read", state.path("read").asInt());
                    state = next;
                } else {
                    state.put("page", b.cursor());
                }
            } else {
                if (b.cursor() != null) state.put("live", b.cursor());
                if (b.done()) break;
            }
        }
        c.setSyncCursor(state.toString());
        connections.save(c);
        return Optional.of(new Result(read, kept, privateSkipped));
    }

    /** Avancement de la lecture d'une boîte du membre. */
    public static Progress progress(IntegrationConnection c) {
        ObjectNode s = state(c.getSyncCursor());
        if (s == null) {
            return new Progress(INITIAL, 0, 0);
        }
        int read = s.path("read").asInt();
        if (!INITIAL.equals(s.path("phase").asText())) {
            return new Progress(LIVE, 100, read);
        }
        Integer percent = null;
        if (s.has("estimate") && s.path("estimate").asInt() > 0) {
            percent = Math.min(99, (int) (100L * read / s.path("estimate").asInt()));
        }
        return new Progress(INITIAL, percent, read);
    }

    // ── rattachement ─────────────────────────────────────────────────────────

    /** Boîte du membre : son adresse et ses adresses privées. */
    record Context(String orgId, String userId, String own, MailPrivateSenders.Rules privates) {}

    Context context(IntegrationConnection c) {
        String own = c.getAccountId() == null ? "" : c.getAccountId().toLowerCase(Locale.ROOT);
        return new Context(
                c.getOrgId(),
                c.getUserId(),
                own,
                privateSenders.rules(c.getOrgId(), c.getUserId()));
    }

    private record Pass(int kept, int privateSkipped) {}

    private Pass process(
            IntegrationConnection c,
            MailConnector connector,
            Context ctx,
            List<MailConnector.Header> headers,
            boolean notify) {
        int kept = 0;
        int privateSkipped = 0;
        for (MailConnector.Header h : headers) {
            Decision d = decide(c, ctx, h);
            if (d.privateSender) privateSkipped++;
            if (d.dossiers.isEmpty()) continue;
            for (Long dossierId : attach(c, connector, ctx, h, d.dossiers, null)) {
                kept++;
                if (notify && !outbound(ctx, h)) {
                    notifyAssigned(c, dossierId, h);
                }
            }
        }
        return new Pass(kept, privateSkipped);
    }

    Optional<MailConnector.Body> body(
            IntegrationConnection c, MailConnector connector, MailConnector.Header h) {
        try {
            return tokens.call(c, t -> connector.body(t, h.id()));
        } catch (MailHttp.Gone e) {
            return Optional.empty(); // effacé chez l'éditeur entre-temps
        }
    }

    /** Pourquoi un e-mail est gardé, et où. */
    record Decision(Set<Long> dossiers, boolean privateSender) {
        static final Decision NONE = new Decision(Set.of(), false);
    }

    Decision decide(IntegrationConnection c, Context ctx, MailConnector.Header h) {
        if (h.draft() || h.confidential()) {
            return Decision.NONE;
        }
        Set<String> people = correspondents(ctx, h);
        if (people.stream().anyMatch(ctx.privates()::matches)) {
            return new Decision(Set.of(), true);
        }
        Set<Long> targets = threadDossiers(c, h);
        if (targets.isEmpty()) {
            targets = new LinkedHashSet<>();
            for (String address : people) {
                for (Dossier d :
                        dossiers.findByLeadEmailAndOrgIdAndStatusNotIn(
                                address, ctx.orgId(), CLOSED)) {
                    targets.add(d.getId());
                }
                for (Dossier d :
                        dossiers.findByPartiesEmailAndOrgIdAndStatusNotIn(
                                address, ctx.orgId(), CLOSED)) {
                    targets.add(d.getId());
                }
            }
        }
        Set<Long> out = new LinkedHashSet<>();
        for (Long id : targets) {
            if (!removed(ctx.orgId(), id, h.key()) && !present(ctx.orgId(), id, h.key())) {
                out.add(id);
            }
        }
        return new Decision(out, false);
    }

    /** Correspondants de l'e-mail hors le membre lui-même. */
    static Set<String> correspondents(Context ctx, MailConnector.Header h) {
        Set<String> all = new LinkedHashSet<>();
        if (h.from() != null) all.add(h.from());
        all.addAll(h.to());
        all.addAll(h.cc());
        all.remove(ctx.own());
        all.removeIf(a -> a == null || a.isBlank());
        return all;
    }

    /** Dossiers où la conversation est déjà rattachée (R-MEL-04). */
    private Set<Long> threadDossiers(IntegrationConnection c, MailConnector.Header h) {
        Set<Long> out = new LinkedHashSet<>();
        if (h.threadId() != null) {
            out.addAll(
                    jdbc.queryForList(
                            "SELECT DISTINCT md.dossier_id FROM message_dossier md JOIN message m ON"
                                    + " m.id = md.message_id JOIN dossier d ON d.id = md.dossier_id"
                                    + " WHERE md.org_id = ? AND m.connection_id = ? AND m.thread_id"
                                    + " = ? AND d.archived_at IS NULL",
                            Long.class,
                            c.getOrgId(),
                            c.getId(),
                            h.threadId()));
        }
        for (String ref : h.references()) {
            out.addAll(
                    jdbc.queryForList(
                            "SELECT DISTINCT md.dossier_id FROM message_dossier md JOIN message m ON"
                                    + " m.id = md.message_id JOIN dossier d ON d.id = md.dossier_id"
                                    + " WHERE md.org_id = ? AND m.org_id = ? AND m.mail_key = ? AND"
                                    + " d.archived_at IS NULL",
                            Long.class,
                            c.getOrgId(),
                            c.getOrgId(),
                            ref));
        }
        return out;
    }

    boolean removed(String orgId, Long dossierId, String key) {
        Integer n =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM mail_dossier_removal WHERE org_id = ? AND dossier_id"
                                + " = ? AND mail_key = ?",
                        Integer.class,
                        orgId,
                        dossierId,
                        key);
        return n != null && n > 0;
    }

    /** L'e-mail de cette clé est-il déjà rattaché à ce dossier ? */
    boolean present(String orgId, Long dossierId, String key) {
        Integer n =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM message_dossier md JOIN message m ON m.id ="
                                + " md.message_id WHERE md.org_id = ? AND md.dossier_id = ? AND"
                                + " m.org_id = ? AND m.mail_key = ?",
                        Integer.class,
                        orgId,
                        dossierId,
                        orgId,
                        key);
        return n != null && n > 0;
    }

    /** Ligne message de l'e-mail dans l'agence, s'il est déjà gardé. */
    Optional<Long> stored(String orgId, String key) {
        return jdbc
                .queryForList(
                        "SELECT id FROM message WHERE org_id = ? AND mail_key = ?",
                        Long.class,
                        orgId,
                        key)
                .stream()
                .findFirst();
    }

    /**
     * Rattache l'e-mail à ces dossiers : une seule ligne message par e-mail dans l'agence (le
     * premier dossier en est le {@code dossier_id}), une ligne message_dossier par dossier. Le
     * contenu n'est demandé à l'éditeur que si l'e-mail n'est pas encore gardé. Renvoie les
     * dossiers où il vient d'être rattaché.
     */
    List<Long> attach(
            IntegrationConnection c,
            MailConnector connector,
            Context ctx,
            MailConnector.Header h,
            Set<Long> dossierIds,
            String attachedBy) {
        List<Long> targets = new ArrayList<>();
        for (Long id : dossierIds) {
            Dossier dossier = dossiers.findById(id).orElse(null);
            // R-INT-09 : jamais hors de l'agence de la connexion.
            if (dossier != null && ctx.orgId().equals(dossier.getOrgId())) targets.add(id);
        }
        if (targets.isEmpty()) {
            return List.of();
        }
        String key = MailText.cut(h.key(), 512);
        Long messageId = stored(ctx.orgId(), key).orElse(null);
        if (messageId == null) {
            Optional<MailConnector.Body> body = body(c, connector, h);
            if (body.isEmpty()) {
                return List.of();
            }
            messageId = save(c, ctx, h, body.get(), targets.get(0)).getId();
            messages.flush();
        }
        List<Long> done = new ArrayList<>();
        for (Long id : targets) {
            if (present(ctx.orgId(), id, key)) continue;
            jdbc.update(
                    "INSERT INTO message_dossier (org_id, message_id, dossier_id, attached_by)"
                            + " VALUES (?, ?, ?, ?)",
                    ctx.orgId(),
                    messageId,
                    id,
                    attachedBy);
            done.add(id);
        }
        return done;
    }

    private MessageEntity save(
            IntegrationConnection c,
            Context ctx,
            MailConnector.Header h,
            MailConnector.Body body,
            Long dossierId) {
        Dossier dossier = dossiers.getReferenceById(dossierId);
        MessageEntity m = new MessageEntity();
        m.setOrgId(ctx.orgId());
        m.setDossier(dossier);
        m.setChannel(MessageChannel.EMAIL);
        m.setDirection(outbound(ctx, h) ? MessageDirection.OUTBOUND : MessageDirection.INBOUND);
        m.setTimestamp(LocalDateTime.ofInstant(h.at(), ZoneId.systemDefault()));
        m.setSubject(MailText.cut(h.subject(), 500));
        m.setFromAddress(MailText.cut(h.from(), 255));
        m.setToAddress(MailText.join(h.to(), 2000));
        m.setCcAddress(MailText.join(h.cc(), 2000));
        m.setTextContent(body.text());
        m.setContent(preview(h.subject(), body.text()));
        m.setConnectionId(c.getId());
        m.setThreadId(MailText.cut(h.threadId(), 255));
        m.setMailKey(MailText.cut(h.key(), 512));
        if (!body.attachments().isEmpty()) {
            List<Map<String, Object>> items = new ArrayList<>();
            for (MailConnector.Attachment a : body.attachments()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", a.id());
                item.put("name", a.name());
                item.put("type", a.type());
                item.put("size", a.size());
                items.add(item);
            }
            m.setAttachmentsJson(Map.of("items", items));
        }
        return messages.save(m);
    }

    static boolean outbound(Context ctx, MailConnector.Header h) {
        return h.sent() || (h.from() != null && h.from().equals(ctx.own()));
    }

    /** Ce que montrent la liste « Tous les canaux » et la chronologie : l'objet puis le début. */
    static String preview(String subject, String text) {
        String start = text == null ? "" : MailText.cut(text, 1000);
        if (subject == null || subject.isBlank()) return start;
        return start.isBlank() ? subject : subject + "\n" + start;
    }

    private void notifyAssigned(IntegrationConnection c, Long dossierId, MailConnector.Header h) {
        Dossier d = dossiers.findById(dossierId).orElse(null);
        if (d == null || d.getAssignedTo() == null || d.getAssignedTo().equals(c.getUserId())) {
            return;
        }
        notifications.createInAppNotification(
                c.getOrgId(),
                dossierId,
                d.getAssignedTo(),
                "Nouvel e-mail sur un dossier",
                (h.subject() == null ? "Sans objet" : MailText.cut(h.subject(), 200))
                        + (h.from() == null ? "" : " · " + h.from()),
                "/pro/dossiers/" + dossierId + "?echanges=emails");
    }

    // ── fermeture ────────────────────────────────────────────────────────────

    /**
     * Avant la fermeture d'une boîte. Par défaut, les e-mails rattachés restent dans les dossiers
     * (EX-INT-010, 011) ; avec {@code purge}, ceux que cette boîte a lus en premier sont effacés,
     * avec leurs rattachements (message_dossier part avec la ligne message). La lecture reprendra
     * du début si le membre relie de nouveau la boîte.
     */
    @Override
    public void beforeClose(IntegrationConnection connection, boolean purge) {
        connection.setSyncCursor(null);
        if (!purge) {
            return;
        }
        messages.flush();
        int n =
                jdbc.update(
                        "DELETE FROM message WHERE org_id = ? AND connection_id = ? AND channel ="
                                + " 'EMAIL'",
                        connection.getOrgId(),
                        connection.getId());
        log.info("Boîte {} fermée avec effacement : {} e-mails retirés", connection.getId(), n);
    }

    /** Boîtes qui synchronisent. */
    List<IntegrationConnection> live() {
        return connections.findByProductAndStatusIn(
                IntegrationProduct.MAIL,
                EnumSet.of(
                        ConnectionStatus.CONNECTEE,
                        ConnectionStatus.INCOMPLETE,
                        ConnectionStatus.EN_ERREUR));
    }

    // ── état de lecture ──────────────────────────────────────────────────────

    static ObjectNode state(String cursor) {
        if (cursor == null || cursor.isBlank()) return null;
        try {
            JsonNode n = MailHttp.JSON.readTree(cursor);
            return n instanceof ObjectNode o && o.has("phase") ? o : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static ObjectNode initialState(Instant since, String live) {
        ObjectNode s = MailHttp.JSON.createObjectNode();
        s.put("phase", INITIAL);
        s.put("since", since.getEpochSecond());
        s.put("read", 0);
        if (live != null) s.put("live", live);
        return s;
    }

    private static ObjectNode liveState(String live) {
        ObjectNode s = MailHttp.JSON.createObjectNode();
        s.put("phase", LIVE);
        if (live != null) s.put("live", live);
        return s;
    }

    private static String text(JsonNode s, String field) {
        String v = s.path(field).asText(null);
        return v == null || v.isBlank() ? null : v;
    }
}
