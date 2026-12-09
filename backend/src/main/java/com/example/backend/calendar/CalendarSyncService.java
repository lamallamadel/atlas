package com.example.backend.calendar;

import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Agenda Google ou Outlook d'un membre de l'agence. Connexion OAuth (jetons chiffrés), puis à
 * chaque synchronisation : ses rendez-vous Atlas des 90 prochains jours deviennent des événements
 * (créés, modifiés, retirés quand le rendez-vous est annulé ou n'est plus le sien), et ses plages
 * occupées des 30 prochains jours sont relevées pour que la réservation de visites en ligne ne les
 * propose pas.
 */
@Service
public class CalendarSyncService {

    private static final Logger log = LoggerFactory.getLogger(CalendarSyncService.class);

    public static final String CONNECTED = "CONNECTED";

    /** Le fournisseur a retiré l'accès : il faut reconnecter. */
    public static final String RECONNECT = "RECONNECT";

    static final int PUSH_DAYS = 90;
    static final int BUSY_DAYS = 30;

    public record Status(
            List<String> availableProviders,
            String provider,
            String accountEmail,
            String status,
            LocalDateTime lastSyncAt,
            String lastError,
            long eventsPushed,
            long busyBlocks) {}

    private final Map<String, CalendarProvider> providers = new HashMap<>();
    private final CalendarConnectionRepository connections;
    private final CalendarOAuthStateRepository states;
    private final CalendarEventLinkRepository links;
    private final CalendarBusyBlockRepository blocks;
    private final AppointmentRepository appointments;
    private final OrgScope orgScope;
    private final String baseUrl;
    private final ZoneId zone;
    private final SecureRandom random = new SecureRandom();
    Clock clock;

    public CalendarSyncService(
            List<CalendarProvider> all,
            CalendarConnectionRepository connections,
            CalendarOAuthStateRepository states,
            CalendarEventLinkRepository links,
            CalendarBusyBlockRepository blocks,
            AppointmentRepository appointments,
            OrgScope orgScope,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String baseUrl,
            @Value("${atlas.visits.zone:Africa/Casablanca}") String zone) {
        all.forEach(p -> providers.put(p.id(), p));
        this.connections = connections;
        this.states = states;
        this.links = links;
        this.blocks = blocks;
        this.appointments = appointments;
        this.orgScope = orgScope;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.zone = ZoneId.of(zone);
        this.clock = Clock.system(this.zone);
    }

    String redirectUri() {
        return baseUrl + "/api/v1/portal/calendar/oauth/callback";
    }

    String settingsUrl(String outcome) {
        return baseUrl + "/pro/parametres/agenda?agenda=" + outcome;
    }

    private static String me() {
        return CurrentUser.id()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    // ── écran du membre ──────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Status status() {
        List<String> available =
                providers.values().stream()
                        .filter(CalendarProvider::configured)
                        .map(CalendarProvider::id)
                        .sorted()
                        .toList();
        return connections
                .findByOrgIdAndUserId(TenantContext.getOrgId(), me())
                .map(
                        c ->
                                new Status(
                                        available,
                                        c.getProvider(),
                                        c.getAccountEmail(),
                                        c.getStatus(),
                                        c.getLastSyncAt(),
                                        c.getLastError(),
                                        links.countByConnectionId(c.getId()),
                                        blocks.countByConnectionId(c.getId())))
                .orElse(new Status(available, null, null, null, null, null, 0, 0));
    }

    /** Adresse de connexion chez le fournisseur ; le retour arrive sur {@link #callback}. */
    @Transactional
    public String start(String providerId) {
        CalendarProvider p = provider(providerId);
        if (!p.configured()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "PROVIDER_NOT_CONFIGURED: la connexion à cet agenda n'est pas encore ouverte"
                            + " sur Atlas.");
        }
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        CalendarOAuthState s = new CalendarOAuthState();
        s.setOrgId(TenantContext.getOrgId());
        s.setUserId(me());
        s.setProvider(p.id());
        s.setStateHash(sha256(state));
        LocalDateTime now = LocalDateTime.now(clock);
        s.setExpiresAt(now.plusMinutes(10));
        s.setCreatedAt(now);
        s.setUpdatedAt(now);
        states.save(s);
        return p.authorizationUrl(state, redirectUri());
    }

    /**
     * Retour du fournisseur (sans session Atlas) : le « state » désigne le membre et son agence.
     * Renvoie l'adresse de l'écran Agenda, avec le résultat.
     */
    @Transactional
    public String callback(String code, String state, String error) {
        if (state == null || state.isBlank()) {
            return settingsUrl("erreur");
        }
        Optional<CalendarOAuthState> found = states.findByStateHash(sha256(state));
        if (found.isEmpty()) {
            return settingsUrl("erreur");
        }
        CalendarOAuthState s = found.get();
        states.delete(s);
        if (s.getExpiresAt().isBefore(LocalDateTime.now(clock))
                || error != null
                || code == null
                || code.isBlank()) {
            return settingsUrl(error != null ? "refus" : "erreur");
        }
        CalendarProvider p = provider(s.getProvider());
        try {
            CalendarProvider.Tokens t = p.exchange(code, redirectUri());
            String email = p.accountEmail(t.accessToken());
            CalendarConnection c =
                    orgScope.as(
                            s.getOrgId(),
                            () -> {
                                CalendarConnection existing =
                                        connections
                                                .findByOrgIdAndUserId(s.getOrgId(), s.getUserId())
                                                .orElse(null);
                                if (existing != null) {
                                    // Autre compte ou autre fournisseur : on repart de zéro.
                                    connections.delete(existing);
                                    connections.flush();
                                }
                                CalendarConnection n = new CalendarConnection();
                                n.setOrgId(s.getOrgId());
                                n.setUserId(s.getUserId());
                                n.setProvider(p.id());
                                n.setAccountEmail(email);
                                store(n, t);
                                n.setStatus(CONNECTED);
                                n.setCreatedAt(LocalDateTime.now(clock));
                                return connections.save(n);
                            });
            orgScope.run(s.getOrgId(), () -> syncQuietly(c));
            return settingsUrl("connecte");
        } catch (CalendarProvider.AuthException | CalendarProvider.ProviderException e) {
            log.warn("Connexion d'agenda {} échouée : {}", p.id(), e.getMessage());
            return settingsUrl("erreur");
        }
    }

    @Transactional
    public Status syncMine() {
        CalendarConnection c =
                connections
                        .findByOrgIdAndUserId(TenantContext.getOrgId(), me())
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Aucun agenda connecté."));
        syncQuietly(c);
        return status();
    }

    /** Déconnecte : les rendez-vous Atlas poussés sont retirés de l'agenda (au mieux). */
    @Transactional
    public void disconnect() {
        connections
                .findByOrgIdAndUserId(TenantContext.getOrgId(), me())
                .ifPresent(
                        c -> {
                            try {
                                String access = access(c);
                                CalendarProvider p = provider(c.getProvider());
                                for (CalendarEventLink l : links.findByConnectionId(c.getId())) {
                                    p.deleteEvent(access, l.getExternalId());
                                }
                            } catch (RuntimeException e) {
                                log.info(
                                        "Événements non retirés à la déconnexion : {}",
                                        e.getMessage());
                            }
                            blocks.deleteByConnection(c.getId());
                            links.deleteAll(links.findByConnectionId(c.getId()));
                            connections.delete(c);
                        });
    }

    // ── synchronisation ──────────────────────────────────────────────────────

    /** Synchronise sans lever : le résultat est noté sur la connexion. */
    @Transactional
    public void syncQuietly(CalendarConnection c) {
        try {
            sync(c);
            c.setStatus(CONNECTED);
            c.setLastError(null);
        } catch (CalendarProvider.AuthException e) {
            c.setStatus(RECONNECT);
            c.setLastError("L’accès à votre agenda a été retiré : reconnectez-le.");
        } catch (CalendarProvider.ProviderException e) {
            c.setLastError("Synchronisation incomplète : " + e.getMessage());
        } catch (java.time.DateTimeException e) {
            c.setLastError("Synchronisation incomplète : réponse inattendue du fournisseur.");
        }
        c.setUpdatedAt(LocalDateTime.now(clock));
        connections.save(c);
    }

    void sync(CalendarConnection c) {
        CalendarProvider p = provider(c.getProvider());
        String access = access(c);
        LocalDateTime now = LocalDateTime.now(clock);

        // 1. Rendez-vous Atlas → événements.
        Map<Long, CalendarEventLink> pushed = new HashMap<>();
        links.findByConnectionId(c.getId()).forEach(l -> pushed.put(l.getAppointmentId(), l));
        for (AppointmentEntity a :
                appointments.findForAgent(
                        c.getOrgId(), c.getUserId(), now.minusDays(1), now.plusDays(PUSH_DAYS))) {
            CalendarEventLink link = pushed.remove(a.getId());
            if (a.getStatus() == AppointmentStatus.CANCELLED) {
                if (link != null) {
                    p.deleteEvent(access, link.getExternalId());
                    links.delete(link);
                }
                continue;
            }
            CalendarProvider.Event ev = event(a);
            String hash = sha256(ev.toString());
            if (link == null) {
                saveLink(c, a.getId(), p.createEvent(access, ev), hash);
            } else if (!hash.equals(link.getContentHash())) {
                try {
                    p.updateEvent(access, link.getExternalId(), ev);
                    link.setContentHash(hash);
                    link.setUpdatedAt(now);
                    links.save(link);
                } catch (CalendarProvider.ProviderException gone) {
                    if (!"EVENT_GONE".equals(gone.getMessage())) {
                        throw gone;
                    }
                    // Supprimé de l'agenda à la main : on le recrée.
                    links.delete(link);
                    links.flush();
                    saveLink(c, a.getId(), p.createEvent(access, ev), hash);
                }
            }
        }
        // Liens restants : rendez-vous supprimé ou confié à un autre agent → événement retiré ;
        // rendez-vous passé → l'événement reste tel quel.
        for (CalendarEventLink l : pushed.values()) {
            Optional<AppointmentEntity> a = appointments.findById(l.getAppointmentId());
            boolean gone =
                    a.isEmpty()
                            || !c.getUserId().equals(a.get().getAssignedTo())
                            || a.get().getStatus() == AppointmentStatus.CANCELLED;
            if (gone) {
                p.deleteEvent(access, l.getExternalId());
                links.delete(l);
            }
        }

        // 2. Plages occupées de l'agenda externe (30 jours).
        Instant from = now.atZone(zone).toInstant();
        List<CalendarProvider.Interval> busy =
                p.busy(access, from, from.plusSeconds(BUSY_DAYS * 86400L));
        blocks.deleteByConnection(c.getId());
        for (CalendarProvider.Interval i : busy) {
            CalendarBusyBlock b = new CalendarBusyBlock();
            b.setOrgId(c.getOrgId());
            b.setConnectionId(c.getId());
            b.setUserId(c.getUserId());
            b.setStartAt(LocalDateTime.ofInstant(i.start(), zone));
            b.setEndAt(LocalDateTime.ofInstant(i.end(), zone));
            b.setCreatedAt(now);
            b.setUpdatedAt(now);
            blocks.save(b);
        }
        c.setLastSyncAt(now);
    }

    private void saveLink(
            CalendarConnection c, Long appointmentId, String externalId, String hash) {
        CalendarEventLink l = new CalendarEventLink();
        l.setOrgId(c.getOrgId());
        l.setConnectionId(c.getId());
        l.setAppointmentId(appointmentId);
        l.setExternalId(externalId);
        l.setContentHash(hash);
        LocalDateTime now = LocalDateTime.now(clock);
        l.setCreatedAt(now);
        l.setUpdatedAt(now);
        links.save(l);
    }

    CalendarProvider.Event event(AppointmentEntity a) {
        String client = a.getDossier() == null ? null : a.getDossier().getLeadName();
        String title =
                "Rendez-vous Atlas" + (client == null || client.isBlank() ? "" : " — " + client);
        StringBuilder d = new StringBuilder();
        if (a.getNotes() != null && !a.getNotes().isBlank()) {
            d.append(a.getNotes().trim()).append("\n\n");
        }
        if (a.getDossier() != null) {
            d.append("Dossier : ")
                    .append(baseUrl)
                    .append("/pro/dossiers/")
                    .append(a.getDossier().getId());
        }
        LocalDateTime end = a.getEndTime() != null ? a.getEndTime() : a.getStartTime().plusHours(1);
        return new CalendarProvider.Event(
                title,
                d.toString(),
                a.getLocation() == null || a.getLocation().isBlank() ? null : a.getLocation(),
                a.getStartTime().atZone(zone).toInstant(),
                end.atZone(zone).toInstant());
    }

    /** Jeton d'accès valable (renouvelé une minute avant l'échéance). */
    private String access(CalendarConnection c) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (c.getAccessToken() != null
                && c.getTokenExpiresAt() != null
                && c.getTokenExpiresAt().isAfter(now.plusMinutes(1))) {
            return c.getAccessToken();
        }
        if (c.getRefreshToken() == null) {
            throw new CalendarProvider.AuthException("Pas de jeton de renouvellement.");
        }
        store(c, provider(c.getProvider()).refresh(c.getRefreshToken()));
        return c.getAccessToken();
    }

    private void store(CalendarConnection c, CalendarProvider.Tokens t) {
        c.setAccessToken(t.accessToken());
        if (t.refreshToken() != null) {
            c.setRefreshToken(t.refreshToken());
        }
        LocalDateTime now = LocalDateTime.now(clock);
        c.setTokenExpiresAt(now.plusSeconds(Math.max(60, t.expiresInSeconds())));
        c.setUpdatedAt(now);
    }

    private CalendarProvider provider(String id) {
        CalendarProvider p = id == null ? null : providers.get(id.toUpperCase());
        if (p == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Agenda inconnu : " + id);
        }
        return p;
    }

    static String sha256(String s) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
