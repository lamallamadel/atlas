package com.example.backend.assistant;

import com.example.backend.assistant.AssistantDigests.Digest;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.mandate.OrgScope;
import com.example.backend.owner.PlatformAlert;
import com.example.backend.owner.PlatformAlertSender;
import com.example.backend.platform.SuspendedOrganizations;
import com.example.backend.security.AccessPolicy;
import com.example.backend.service.NotificationService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Tâches programmées d'Atlas IA (étape 4). Chaque personne active les siennes ; une tâche n'existe
 * qu'une fois activée (rien n'est envoyé à qui ne l'a pas demandé). La page est écrite sans modèle
 * ({@link AssistantDigests}), rangée dans les conversations de la personne, signalée par une
 * notification et, si elle le veut, par e-mail. Une clé par envoi ({@code BRIEF:2026-12-22}, {@code
 * VISITE:<rendez-vous>}) empêche tout doublon, même si deux serveurs passent en même temps.
 */
@Service
public class AssistantSchedules {

    private static final Logger log = LoggerFactory.getLogger(AssistantSchedules.class);
    static final ZoneId MOROCCO = ZoneId.of("Africa/Casablanca");

    /** Fenêtres d'envoi : un serveur arrêté à l'heure dite rattrape l'envoi dans ces heures-là. */
    static final LocalTime BRIEF_FROM = LocalTime.of(8, 0);

    static final LocalTime BRIEF_TO = LocalTime.of(12, 0);
    static final LocalTime FOLLOW_UPS_FROM = LocalTime.of(18, 0);
    static final LocalTime FOLLOW_UPS_TO = LocalTime.of(22, 0);
    static final LocalTime WEEK_FROM = LocalTime.of(9, 0);
    static final LocalTime WEEK_TO = LocalTime.of(13, 0);

    /** Préparation envoyée entre 45 et 75 minutes avant le rendez-vous. */
    static final int VISIT_MIN_BEFORE = 45;

    static final int VISIT_MAX_BEFORE = 75;

    public record ScheduleView(
            String kind,
            String label,
            String description,
            String when,
            boolean enabled,
            boolean email,
            boolean whatsapp,
            boolean available,
            LocalDateTime lastRunAt,
            Long lastConversationId) {}

    /** Résultat d'un envoi demandé à la main ; {@code conversationId} null s'il n'y avait rien. */
    public record RunResult(Long conversationId, String title, String message) {}

    private final AssistantScheduleRepository schedules;
    private final AssistantScheduleRunRepository runs;
    private final AssistantConversationRepository conversations;
    private final AssistantMessageRepository messages;
    private final AssistantDigests digests;
    private final AssistantSettings settings;
    private final NotificationService notifications;
    private final PlatformAlertSender mail;
    private final AssistantWhatsApp whatsApp;
    private final EntitlementService entitlements;
    private final SuspendedOrganizations suspended;
    private final OrgScope orgScope;
    private final TransactionTemplate tx;
    private final String publicBaseUrl;

    public AssistantSchedules(
            AssistantScheduleRepository schedules,
            AssistantScheduleRunRepository runs,
            AssistantConversationRepository conversations,
            AssistantMessageRepository messages,
            AssistantDigests digests,
            AssistantSettings settings,
            NotificationService notifications,
            PlatformAlertSender mail,
            AssistantWhatsApp whatsApp,
            EntitlementService entitlements,
            SuspendedOrganizations suspended,
            OrgScope orgScope,
            TransactionTemplate tx,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl) {
        this.schedules = schedules;
        this.runs = runs;
        this.conversations = conversations;
        this.messages = messages;
        this.digests = digests;
        this.settings = settings;
        this.notifications = notifications;
        this.mail = mail;
        this.whatsApp = whatsApp;
        this.entitlements = entitlements;
        this.suspended = suspended;
        this.orgScope = orgScope;
        this.tx = tx;
        this.publicBaseUrl = publicBaseUrl;
    }

    // ------------------------------------------------------------------ écran

    /** Les tâches de la personne connectée, activées ou non (la semaine : managers). */
    public List<ScheduleView> list() {
        String user = user();
        boolean manager = AccessPolicy.isManagerOrAdmin();
        List<ScheduleView> out = new ArrayList<>();
        for (AssistantScheduleKind kind : AssistantScheduleKind.values()) {
            if (kind.managersOnly() && !manager) {
                continue;
            }
            Optional<AssistantSchedule> s = schedules.findByUserIdAndKind(user, kind);
            Optional<AssistantScheduleRun> last =
                    s.flatMap(x -> runs.findFirstByScheduleIdOrderByIdDesc(x.getId()));
            out.add(
                    new ScheduleView(
                            kind.name(),
                            kind.label(),
                            kind.description(),
                            kind.when(),
                            s.map(AssistantSchedule::isEnabled).orElse(false),
                            s.map(AssistantSchedule::isEmailEnabled).orElse(true),
                            s.map(AssistantSchedule::isWhatsappEnabled).orElse(false),
                            settings.enabled(kind.skill()),
                            s.map(AssistantSchedule::getLastRunAt).orElse(null),
                            last.map(AssistantScheduleRun::getConversationId).orElse(null)));
        }
        return out;
    }

    /** Active, coupe, ou choisit l'e-mail d'une tâche ; nom et e-mail repris du jeton. */
    public ScheduleView set(String code, boolean enabled, boolean email) {
        return set(code, enabled, email, null);
    }

    /**
     * Comme {@link #set(String, boolean, boolean)} ; {@code whatsapp} null garde le choix, vrai
     * demande un numéro relié (409 {@code WHATSAPP_NOT_LINKED}).
     */
    public ScheduleView set(String code, boolean enabled, boolean email, Boolean whatsapp) {
        AssistantScheduleKind kind = kind(code);
        String user = user();
        if (Boolean.TRUE.equals(whatsapp) && !whatsApp.linked(TenantContext.getOrgId(), user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "WHATSAPP_NOT_LINKED");
        }
        tx.executeWithoutResult(
                st -> {
                    AssistantSchedule s =
                            schedules
                                    .findByUserIdAndKind(user, kind)
                                    .orElseGet(
                                            () -> {
                                                AssistantSchedule created = new AssistantSchedule();
                                                created.setOrgId(TenantContext.getOrgId());
                                                created.setUserId(user);
                                                created.setKind(kind);
                                                return created;
                                            });
                    s.setEnabled(enabled);
                    s.setEmailEnabled(email);
                    if (whatsapp != null) {
                        s.setWhatsappEnabled(whatsapp);
                    }
                    s.setUserName(CurrentUser.displayName().orElse(null));
                    s.setUserEmail(CurrentUser.email().orElse(null));
                    schedules.save(s);
                });
        return list().stream().filter(v -> v.kind().equals(kind.name())).findFirst().orElseThrow();
    }

    /**
     * Envoie la page tout de suite, pour la voir sans attendre l'heure (« Recevoir maintenant »).
     * Pas d'e-mail : la personne est devant l'écran.
     */
    public RunResult runNow(String code) {
        AssistantScheduleKind kind = kind(code);
        if (!settings.enabled(kind.skill())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "SKILL_DISABLED");
        }
        String user = user();
        String orgId = TenantContext.getOrgId();
        AssistantSchedule s =
                tx.execute(
                        st ->
                                schedules
                                        .findByUserIdAndKind(user, kind)
                                        .orElseGet(
                                                () -> {
                                                    AssistantSchedule created =
                                                            new AssistantSchedule();
                                                    created.setOrgId(orgId);
                                                    created.setUserId(user);
                                                    created.setKind(kind);
                                                    created.setEnabled(false);
                                                    created.setUserName(
                                                            CurrentUser.displayName().orElse(null));
                                                    created.setUserEmail(
                                                            CurrentUser.email().orElse(null));
                                                    return schedules.save(created);
                                                }));
        LocalDateTime now = LocalDateTime.now();
        Optional<Digest> page =
                switch (kind) {
                    case BRIEF -> Optional.of(digests.brief(orgId, user, today()));
                    case RELANCES -> Optional.of(digests.followUps(orgId, user, now));
                    case SEMAINE ->
                            Optional.of(digests.week(orgId, AssistantDigests.mondayOf(today())));
                    case VISITES ->
                            digests.appointmentsStarting(orgId, user, now, now.plusDays(1)).stream()
                                    .findFirst()
                                    .flatMap(id -> digests.visit(orgId, user, id));
                };
        if (page.isEmpty()) {
            return new RunResult(null, null, "Aucun rendez-vous dans les 24 prochaines heures.");
        }
        Long conv = deliver(s, "MANUEL:" + System.currentTimeMillis(), page.get(), false, false);
        return new RunResult(conv, page.get().title(), "Page prête dans vos conversations.");
    }

    // ------------------------------------------------------------------ tâche de fond

    @Scheduled(cron = "${atlas.assistant.schedules.cron:0 */5 * * * *}", zone = "Africa/Casablanca")
    public void tick() {
        runDue(ZonedDateTime.now(MOROCCO));
    }

    /** Fait les envois dus à {@code at} (heure du Maroc) ; renvoie le nombre de pages envoyées. */
    public int runDue(ZonedDateTime at) {
        int sent = 0;
        List<AssistantSchedule> all;
        try {
            all = schedules.findAllEnabled();
        } catch (RuntimeException e) {
            log.warn("Tâches programmées non lues : {}", e.getMessage());
            return 0;
        }
        for (AssistantSchedule s : all) {
            try {
                sent += runOne(s, at);
            } catch (RuntimeException e) {
                log.warn("Tâche programmée {} non envoyée : {}", s.getId(), e.getMessage());
            }
        }
        return sent;
    }

    private int runOne(AssistantSchedule s, ZonedDateTime at) {
        String orgId = s.getOrgId();
        if (suspended.isSuspended(orgId)
                || !entitlements.isEnabled(orgId, Feature.MODULE_ASSISTANT)) {
            return 0;
        }
        boolean skillOn = orgScope.as(orgId, () -> settings.enabled(s.getKind().skill()));
        if (!skillOn) {
            return 0;
        }
        LocalDate day = at.toLocalDate();
        LocalTime time = at.toLocalTime();
        boolean weekday = day.getDayOfWeek().getValue() <= 5;
        // Heure de la machine, comme les autres dates de l'application.
        LocalDateTime now = at.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        String user = s.getUserId();
        switch (s.getKind()) {
            case BRIEF -> {
                if (weekday && in(time, BRIEF_FROM, BRIEF_TO)) {
                    return deliverOnce(
                            s, "BRIEF:" + day, () -> Optional.of(digests.brief(orgId, user, day)));
                }
            }
            case RELANCES -> {
                if (weekday && in(time, FOLLOW_UPS_FROM, FOLLOW_UPS_TO)) {
                    return deliverOnce(
                            s,
                            "RELANCES:" + day,
                            () -> Optional.of(digests.followUps(orgId, user, now)));
                }
            }
            case SEMAINE -> {
                if (day.getDayOfWeek() == DayOfWeek.MONDAY && in(time, WEEK_FROM, WEEK_TO)) {
                    return deliverOnce(
                            s, "SEMAINE:" + day, () -> Optional.of(digests.week(orgId, day)));
                }
            }
            case VISITES -> {
                int n = 0;
                for (Long id :
                        digests.appointmentsStarting(
                                orgId,
                                user,
                                now.plusMinutes(VISIT_MIN_BEFORE),
                                now.plusMinutes(VISIT_MAX_BEFORE))) {
                    n += deliverOnce(s, "VISITE:" + id, () -> digests.visit(orgId, user, id));
                }
                return n;
            }
        }
        return 0;
    }

    private int deliverOnce(
            AssistantSchedule s, String key, java.util.function.Supplier<Optional<Digest>> page) {
        if (runs.existsByScheduleIdAndRunKey(s.getId(), key)) {
            return 0;
        }
        Optional<Digest> d = page.get();
        if (d.isEmpty()) {
            return 0;
        }
        // Rien à relancer : la clé est notée, sans page ni notification.
        if (d.get().empty() && s.getKind() == AssistantScheduleKind.RELANCES) {
            mark(s, key, null);
            return 0;
        }
        return deliver(s, key, d.get(), s.isEmailEnabled(), s.isWhatsappEnabled()) != null ? 1 : 0;
    }

    /**
     * Range la page dans une nouvelle conversation de la personne, note l'envoi, puis prévient
     * (notification, e-mail si voulu) une fois tout enregistré. Une clé déjà prise : rien.
     */
    private Long deliver(
            AssistantSchedule s, String key, Digest page, boolean email, boolean byWhatsApp) {
        Long conversationId;
        try {
            conversationId =
                    tx.execute(
                            st -> {
                                AssistantConversation c = new AssistantConversation();
                                c.setOrgId(s.getOrgId());
                                c.setUserId(s.getUserId());
                                c.setTitle(cut(page.title(), 200));
                                c.setUpdatedAt(LocalDateTime.now());
                                conversations.saveAndFlush(c);
                                AssistantMessage m = new AssistantMessage();
                                m.setOrgId(s.getOrgId());
                                m.setConversationId(c.getId());
                                m.setRole(AssistantMessage.ASSISTANT);
                                m.setContent(page.text());
                                messages.save(m);
                                AssistantScheduleRun run = new AssistantScheduleRun();
                                run.setOrgId(s.getOrgId());
                                run.setScheduleId(s.getId());
                                run.setRunKey(key);
                                run.setConversationId(c.getId());
                                runs.saveAndFlush(run);
                                AssistantSchedule fresh = schedules.findById(s.getId()).orElse(s);
                                fresh.setLastRunAt(LocalDateTime.now());
                                schedules.save(fresh);
                                return c.getId();
                            });
        } catch (DataIntegrityViolationException e) {
            return null;
        }
        String path = "/pro/assistant?conversation=" + conversationId;
        try {
            notifications.createInAppNotification(
                    s.getOrgId(),
                    null,
                    s.getUserId(),
                    "Atlas IA : " + page.title(),
                    firstLine(page.text()),
                    path);
        } catch (RuntimeException e) {
            log.warn("Notification de la tâche {} non créée : {}", s.getId(), e.getMessage());
        }
        if (email && s.getUserEmail() != null && !s.getUserEmail().isBlank()) {
            try {
                mail.send(
                        new PlatformAlert(
                                PlatformAlert.Audience.AGENCY,
                                null,
                                s.getUserEmail(),
                                plain(page.text()),
                                "Atlas IA : " + page.title(),
                                null,
                                publicBaseUrl + path,
                                false,
                                true));
            } catch (RuntimeException e) {
                log.warn("E-mail de la tâche {} non envoyé : {}", s.getId(), e.getMessage());
            }
        }
        if (byWhatsApp) {
            whatsApp.sendPage(
                    s.getOrgId(),
                    s.getUserId(),
                    conversationId,
                    page.title(),
                    s.getKind().whatsappLabel(),
                    firstLine(page.text()),
                    page.text());
        }
        return conversationId;
    }

    private void mark(AssistantSchedule s, String key, Long conversationId) {
        try {
            tx.executeWithoutResult(
                    st -> {
                        AssistantScheduleRun run = new AssistantScheduleRun();
                        run.setOrgId(s.getOrgId());
                        run.setScheduleId(s.getId());
                        run.setRunKey(key);
                        run.setConversationId(conversationId);
                        runs.saveAndFlush(run);
                    });
        } catch (DataIntegrityViolationException e) {
            // Déjà notée par un autre passage.
        }
    }

    // ------------------------------------------------------------------ outils

    /** Texte simple pour l'e-mail : sans gras, liens réduits à leur titre. */
    static String plain(String text) {
        return text.replace("**", "").replaceAll("\\[([^\\]]+)\\]\\((/pro/[^)]*)\\)", "$1");
    }

    private static String firstLine(String text) {
        String t = plain(text).replaceAll("\\s+", " ").trim();
        return t.length() <= 180 ? t : t.substring(0, 179) + "…";
    }

    private static boolean in(LocalTime t, LocalTime from, LocalTime to) {
        return !t.isBefore(from) && t.isBefore(to);
    }

    private static LocalDate today() {
        return LocalDate.now(MOROCCO);
    }

    private static AssistantScheduleKind kind(String code) {
        try {
            AssistantScheduleKind k = AssistantScheduleKind.valueOf(code);
            if (k.managersOnly() && !AccessPolicy.isManagerOrAdmin()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "MANAGERS_ONLY");
            }
            return k;
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "SCHEDULE_NOT_FOUND");
        }
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    private static String user() {
        return CurrentUser.id()
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.FORBIDDEN, "USER_REQUIRED"));
    }

    static List<String> kinds() {
        return Arrays.stream(AssistantScheduleKind.values()).map(Enum::name).toList();
    }
}
