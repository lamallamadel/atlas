package com.example.backend.integrations.mail;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.MessageEntity;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationAccess;
import com.example.backend.integrations.connections.IntegrationApps;
import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.IntegrationProduct;
import com.example.backend.integrations.connections.IntegrationTokenService;
import com.example.backend.integrations.connections.ScopeLevel;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MessageRepository;
import com.example.backend.security.DossierScope;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Ce que les membres font des e-mails (SF-17 lot 1) : lire ceux d'un dossier (EX-MEL-010, 011), en
 * retirer un, chercher dans sa propre boîte et rattacher une conversation à la main (EX-MEL-006),
 * tenir ses adresses privées (EX-MEL-007). La boîte d'un membre n'est lue que par lui : un autre
 * membre ne voit que les e-mails rattachés aux dossiers qu'il peut ouvrir.
 */
@Service
public class MailService {

    static final int SEARCH_MAX = 20;

    public record AttachmentView(String name, String type, long size) {}

    public record EmailView(
            Long id,
            Long dossierId,
            String direction,
            String from,
            List<String> to,
            List<String> cc,
            String subject,
            String preview,
            String text,
            LocalDateTime at,
            List<AttachmentView> attachments,
            boolean attachedByHand,
            boolean canRemove) {}

    public record SearchHit(
            Long connectionId,
            String mailbox,
            String id,
            String threadId,
            String from,
            List<String> to,
            String subject,
            LocalDateTime at,
            boolean privateSender,
            boolean inDossier) {}

    public record AttachRequest(Long connectionId, String threadId) {}

    public record AttachResult(int attached, int alreadyThere, int privateSkipped) {}

    public record MailboxView(
            Long connectionId,
            String app,
            String account,
            String status,
            String phase,
            Integer percent,
            int read) {}

    private final IntegrationConnectionRepository connections;
    private final IntegrationTokenService tokens;
    private final IntegrationAccess access;
    private final MailSyncService sync;
    private final MailPrivateSenders privateSenders;
    private final DossierRepository dossiers;
    private final MessageRepository messages;
    private final JdbcTemplate jdbc;

    public MailService(
            IntegrationConnectionRepository connections,
            IntegrationTokenService tokens,
            IntegrationAccess access,
            MailSyncService sync,
            MailPrivateSenders privateSenders,
            DossierRepository dossiers,
            MessageRepository messages,
            JdbcTemplate jdbc) {
        this.connections = connections;
        this.tokens = tokens;
        this.access = access;
        this.sync = sync;
        this.privateSenders = privateSenders;
        this.dossiers = dossiers;
        this.messages = messages;
        this.jdbc = jdbc;
    }

    // ── e-mails d'un dossier ─────────────────────────────────────────────────

    /** E-mails rattachés au dossier ; 404 pour un dossier que le membre ne peut pas ouvrir. */
    @Transactional(readOnly = true)
    public List<EmailView> ofDossier(Long dossierId) {
        Dossier d = dossier(dossierId);
        String me = me();
        List<EmailView> out = new ArrayList<>();
        for (MessageEntity m :
                messages.findByDossier_IdAndChannelAndMailKeyIsNotNullOrderByTimestampDescIdDesc(
                        d.getId(), MessageChannel.EMAIL)) {
            out.add(view(m, me));
        }
        return out;
    }

    private EmailView view(MessageEntity m, String me) {
        return new EmailView(
                m.getId(),
                m.getDossier().getId(),
                m.getDirection() == MessageDirection.OUTBOUND ? "OUTBOUND" : "INBOUND",
                m.getFromAddress(),
                split(m.getToAddress()),
                split(m.getCcAddress()),
                m.getSubject(),
                MailText.cut(
                        m.getTextContent() == null
                                ? null
                                : m.getTextContent().replaceAll("\\s+", " "),
                        280),
                m.getTextContent(),
                m.getTimestamp(),
                attachments(m),
                m.getAttachedBy() != null,
                canRemove(m, me));
    }

    @SuppressWarnings("unchecked")
    private static List<AttachmentView> attachments(MessageEntity m) {
        Map<String, Object> json = m.getAttachmentsJson();
        if (json == null || !(json.get("items") instanceof List<?> items)) return List.of();
        List<AttachmentView> out = new ArrayList<>();
        for (Object o : items) {
            if (o instanceof Map<?, ?> a) {
                Object size = a.get("size");
                out.add(
                        new AttachmentView(
                                String.valueOf(a.get("name")),
                                a.get("type") == null ? null : String.valueOf(a.get("type")),
                                size instanceof Number n ? n.longValue() : 0L));
            }
        }
        return out;
    }

    /**
     * Retirer un e-mail d'un dossier (§ 7) : administrateur et manager ; un agent, celui qu'il a
     * rattaché, ou que sa propre boîte a rattaché.
     */
    private boolean canRemove(MessageEntity m, String me) {
        if (CurrentUser.hasAnyRole("ADMIN", "MANAGER")) return true;
        if (me.equals(m.getAttachedBy())) return true;
        if (m.getAttachedBy() == null && m.getConnectionId() != null) {
            return connections
                    .findById(m.getConnectionId())
                    .map(c -> me.equals(c.getUserId()))
                    .orElse(false);
        }
        return false;
    }

    /** Retire l'e-mail du dossier ; la synchronisation ne l'y remettra pas. */
    @Transactional
    public void remove(Long messageId, Long dossierId) {
        Dossier d = dossier(dossierId);
        MessageEntity m =
                messages.findById(messageId)
                        .filter(
                                x ->
                                        x.getChannel() == MessageChannel.EMAIL
                                                && x.getMailKey() != null)
                        .filter(x -> x.getDossier().getId().equals(d.getId()))
                        .orElseThrow(() -> notFound("E-mail introuvable dans ce dossier."));
        if (!canRemove(m, me())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "MAIL_REMOVE_FORBIDDEN: seul le membre qui l'a rattaché, un manager ou"
                            + " l'administrateur retire cet e-mail du dossier.");
        }
        String key = m.getMailKey();
        messages.delete(m);
        messages.flush();
        if (!sync.removed(d.getOrgId(), d.getId(), key)) {
            jdbc.update(
                    "INSERT INTO mail_dossier_removal (org_id, dossier_id, mail_key, removed_by)"
                            + " VALUES (?, ?, ?, ?)",
                    d.getOrgId(),
                    d.getId(),
                    key,
                    me());
        }
    }

    // ── recherche et rattachement à la main ─────────────────────────────────

    /** Cherche dans les boîtes du membre ; rien n'est enregistré. */
    @Transactional
    public List<SearchHit> search(String query, Long dossierId) {
        String q = query == null ? "" : query.strip();
        if (q.length() < 2) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Tapez au moins deux caractères à chercher.");
        }
        if (dossierId != null) dossier(dossierId);
        List<IntegrationConnection> mine = mailboxes();
        if (mine.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "MAIL_NOT_CONNECTED: reliez d'abord Gmail ou Outlook.");
        }
        List<SearchHit> out = new ArrayList<>();
        for (IntegrationConnection c : mine) {
            Optional<MailConnector> connector = sync.connector(c);
            if (connector.isEmpty()) continue;
            MailSyncService.Context ctx = sync.context(c);
            Optional<List<MailConnector.Header>> found =
                    tokens.call(
                            c, t -> connector.get().search(t, MailText.cut(q, 200), SEARCH_MAX));
            for (MailConnector.Header h : found.orElse(List.of())) {
                if (h.draft()) continue;
                boolean priv =
                        MailSyncService.correspondents(ctx, h).stream()
                                .anyMatch(ctx.privates()::matches);
                out.add(
                        new SearchHit(
                                c.getId(),
                                c.getAccountLabel(),
                                h.id(),
                                h.threadId(),
                                h.from(),
                                h.to(),
                                h.subject(),
                                LocalDateTime.ofInstant(h.at(), ZoneId.systemDefault()),
                                priv,
                                dossierId != null
                                        && sync.present(c.getOrgId(), dossierId, h.key())));
            }
        }
        out.sort((a, b) -> b.at().compareTo(a.at()));
        return out;
    }

    /**
     * Rattache toute une conversation de la boîte du membre au dossier (EX-MEL-006). La suite de la
     * conversation suivra aussi ce dossier (R-MEL-04). Les e-mails où figure une adresse privée ne
     * sont pas rattachés (R-MEL-02).
     */
    @Transactional
    public AttachResult attach(Long dossierId, AttachRequest r) {
        Dossier d = dossier(dossierId);
        if (r == null
                || r.connectionId() == null
                || r.threadId() == null
                || r.threadId().isBlank()) {
            throw new IllegalArgumentException("Choisissez la conversation à rattacher.");
        }
        IntegrationConnection c = mailbox(r.connectionId());
        access.require(
                c.getOrgId(), CurrentUser.email().orElse(null), c.getProvider(), c.getProduct());
        MailConnector connector =
                sync.connector(c)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.CONFLICT,
                                                "PROVIDER_NOT_CONFIGURED: "
                                                        + IntegrationApps.label(
                                                                c.getProvider(), c.getProduct())
                                                        + " n'est pas ouvert sur Atlas."));
        List<MailConnector.Header> thread =
                tokens.call(c, t -> connector.thread(t, r.threadId().strip()))
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.SERVICE_UNAVAILABLE,
                                                "MAIL_UNAVAILABLE: la boîte ne répond pas pour"
                                                        + " l'instant. Réessayez dans un moment."));
        MailSyncService.Context ctx = sync.context(c);
        String me = me();
        int attached = 0;
        int there = 0;
        int priv = 0;
        for (MailConnector.Header h : thread) {
            if (h.draft()) continue;
            if (MailSyncService.correspondents(ctx, h).stream().anyMatch(ctx.privates()::matches)) {
                priv++;
                continue;
            }
            if (sync.present(d.getOrgId(), d.getId(), h.key())) {
                there++;
                continue;
            }
            Optional<MailConnector.Body> body = sync.body(c, connector, h);
            if (body.isEmpty()) continue;
            jdbc.update(
                    "DELETE FROM mail_dossier_removal WHERE org_id = ? AND dossier_id = ? AND"
                            + " mail_key = ?",
                    d.getOrgId(),
                    d.getId(),
                    h.key());
            if (sync.save(c, ctx, h, body.get(), d.getId(), me) != null) attached++;
        }
        return new AttachResult(attached, there, priv);
    }

    // ── boîtes et adresses privées ──────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<MailboxView> mailboxViews() {
        List<MailboxView> out = new ArrayList<>();
        for (IntegrationConnection c :
                connections.findByOrgIdAndUserIdAndProductOrderByStatusSinceDesc(
                        org(), me(), IntegrationProduct.MAIL)) {
            if (c.getStatus() == ConnectionStatus.DECONNECTEE) continue;
            MailSyncService.Progress p = MailSyncService.progress(c);
            out.add(
                    new MailboxView(
                            c.getId(),
                            IntegrationApps.label(c.getProvider(), c.getProduct()),
                            c.getAccountLabel(),
                            c.getStatus().name(),
                            p.phase(),
                            p.percent(),
                            p.read()));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<String> privateSenders() {
        return privateSenders.list(org(), me());
    }

    @Transactional
    public List<String> replacePrivateSenders(List<String> values) {
        return privateSenders.replace(org(), me(), values);
    }

    // ── outils ──────────────────────────────────────────────────────────────

    private List<IntegrationConnection> mailboxes() {
        return connections
                .findByOrgIdAndUserIdAndProductOrderByStatusSinceDesc(
                        org(), me(), IntegrationProduct.MAIL)
                .stream()
                .filter(c -> c.getScopeLevel() == ScopeLevel.USER && c.getStatus().syncs())
                .toList();
    }

    /** Boîte du membre connecté ; celle d'un autre membre répond 404 (EX-INT-017). */
    private IntegrationConnection mailbox(Long id) {
        String orgId = org();
        String me = me();
        return connections
                .findById(id)
                .filter(c -> orgId.equals(c.getOrgId()))
                .filter(c -> c.getProduct() == IntegrationProduct.MAIL)
                .filter(c -> c.getScopeLevel() == ScopeLevel.USER && me.equals(c.getUserId()))
                .filter(c -> c.getStatus().syncs())
                .orElseThrow(() -> notFound("Boîte introuvable."));
    }

    /** Dossier que le membre peut ouvrir (agence, « mes dossiers », archive) ; 404 sinon. */
    private Dossier dossier(Long id) {
        String orgId = org();
        return dossiers.findById(id)
                .filter(d -> orgId.equals(d.getOrgId()))
                // « Mes dossiers » : vérifié ici aussi, le dossier peut être déjà chargé.
                .filter(d -> DossierScope.isVisibleAssignee(d.getAssignedTo()))
                .orElseThrow(() -> notFound("Dossier introuvable."));
    }

    private static List<String> split(String joined) {
        if (joined == null || joined.isBlank()) return List.of();
        return Arrays.stream(joined.split(","))
                .map(String::strip)
                .filter(s -> !s.isEmpty())
                .toList();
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

    private static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
