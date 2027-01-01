package com.example.backend.integrations;

import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.integrations.IntegrationFeedEntity.Kind;
import com.example.backend.platform.SuspendedOrganizations;
import com.example.backend.service.SyndicationService;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contenu des adresses privées : flux XML des annonces pour Mubawab et Avito, agenda iCal d'un
 * membre. Chaque lecture est datée, ce qui permet d'afficher si le portail ou le calendrier suit
 * vraiment l'adresse.
 */
@Service
public class FeedPublicationService {

    public record FeedContent(String body, String contentType, String fileName) {}

    private static final DateTimeFormatter ICS_UTC =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");

    private final IntegrationFeedRepository feeds;
    private final SyndicationService syndication;
    private final EntityManager em;
    private final ZoneId zone;
    private final String publicBaseUrl;

    private final SuspendedOrganizations suspended;
    private final org.springframework.context.ApplicationEventPublisher events;

    public FeedPublicationService(
            IntegrationFeedRepository feeds,
            SyndicationService syndication,
            EntityManager em,
            @Value("${atlas.visits.zone:Africa/Casablanca}") String zone,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl,
            SuspendedOrganizations suspended,
            org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
        this.suspended = suspended;
        this.feeds = feeds;
        this.syndication = syndication;
        this.em = em;
        this.zone = ZoneId.of(zone);
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** Vide si le jeton est inconnu ou ne correspond pas au format demandé. */
    @Transactional
    public Optional<FeedContent> read(String token, boolean ical) {
        if (token == null || token.length() < 32 || token.length() > 64) {
            return Optional.empty();
        }
        Optional<IntegrationFeedEntity> found = feeds.findByToken(token);
        if (found.isEmpty() || (found.get().getKind() == Kind.ICAL) != ical) {
            return Optional.empty();
        }
        IntegrationFeedEntity feed = found.get();
        if (suspended.isSuspended(feed.getOrgId())) {
            return Optional.empty();
        }
        FeedContent content =
                switch (feed.getKind()) {
                    case MUBAWAB ->
                            new FeedContent(
                                    syndication.generateMubawabFeed(feed.getOrgId()),
                                    "application/xml; charset=UTF-8",
                                    "annonces-mubawab.xml");
                    case AVITO ->
                            new FeedContent(
                                    syndication.generateAvitoFeed(feed.getOrgId()),
                                    "application/xml; charset=UTF-8",
                                    "annonces-avito.xml");
                    case ICAL ->
                            new FeedContent(
                                    calendar(feed.getOrgId(), feed.getUserId()),
                                    "text/calendar; charset=UTF-8",
                                    "agenda-atlas.ics");
                };
        feed.setLastFetchedAt(LocalDateTime.now());
        feed.setFetchCount(feed.getFetchCount() + 1);
        feeds.save(feed);
        if (feed.getUserId() == null && feed.getKind() != Kind.ICAL) {
            // Le flux de l'agence est lu : son alerte « flux non lu » n'a plus de cause (SF-33).
            events.publishEvent(
                    new com.example.backend.listingalert.FeedRead(feed.getOrgId(), feed.getKind()));
        }
        return Optional.of(content);
    }

    /**
     * Rendez-vous du membre, 30 jours en arrière et 180 jours en avant. Les heures, saisies à
     * l'heure du Maroc, sont converties en UTC (le calendrier les affiche à l'heure locale du
     * lecteur). Un rendez-vous annulé reste, avec STATUS:CANCELLED, pour disparaître des agendas.
     */
    String calendar(String orgId, String userId) {
        LocalDateTime now = LocalDateTime.now(zone);
        List<AppointmentEntity> appointments =
                em.createQuery(
                                "select a from AppointmentEntity a left join fetch a.dossier"
                                        + " where a.orgId = :org and a.assignedTo = :user and"
                                        + " a.startTime between :from and :to order by"
                                        + " a.startTime",
                                AppointmentEntity.class)
                        .setParameter("org", orgId)
                        .setParameter("user", userId)
                        .setParameter("from", now.minusDays(30))
                        .setParameter("to", now.plusDays(180))
                        .getResultList();
        StringBuilder ics = new StringBuilder();
        line(ics, "BEGIN:VCALENDAR");
        line(ics, "VERSION:2.0");
        line(ics, "PRODID:-//Atlas Immobilier//Agenda//FR");
        line(ics, "CALSCALE:GREGORIAN");
        line(ics, "METHOD:PUBLISH");
        line(ics, "X-WR-CALNAME:" + text("Atlas — rendez-vous"));
        line(ics, "X-PUBLISHED-TTL:PT1H");
        String stamp = utc(now);
        for (AppointmentEntity a : appointments) {
            Dossier d = a.getDossier();
            String who = d != null && d.getLeadName() != null ? d.getLeadName() : null;
            line(ics, "BEGIN:VEVENT");
            line(ics, "UID:atlas-rdv-" + a.getId() + "@atlas-immobilier");
            line(ics, "DTSTAMP:" + stamp);
            line(ics, "DTSTART:" + utc(a.getStartTime()));
            line(ics, "DTEND:" + utc(a.getEndTime()));
            line(ics, "SUMMARY:" + text(who == null ? "Rendez-vous" : "Rendez-vous — " + who));
            if (a.getLocation() != null && !a.getLocation().isBlank()) {
                line(ics, "LOCATION:" + text(a.getLocation()));
            }
            StringBuilder description = new StringBuilder();
            if (a.getNotes() != null && !a.getNotes().isBlank()) {
                description.append(a.getNotes().trim()).append("\n\n");
            }
            if (d != null) {
                String link = publicBaseUrl + "/pro/dossiers/" + d.getId();
                description.append("Dossier : ").append(link);
                line(ics, "URL:" + link);
            }
            if (description.length() > 0) {
                line(ics, "DESCRIPTION:" + text(description.toString()));
            }
            line(
                    ics,
                    "STATUS:"
                            + (a.getStatus() == AppointmentStatus.CANCELLED
                                    ? "CANCELLED"
                                    : "CONFIRMED"));
            line(ics, "END:VEVENT");
        }
        line(ics, "END:VCALENDAR");
        return ics.toString();
    }

    private String utc(LocalDateTime local) {
        return local.atZone(zone).withZoneSameInstant(ZoneOffset.UTC).format(ICS_UTC);
    }

    /** Texte iCal (RFC 5545 § 3.3.11) : antislash, virgule, point-virgule et retours échappés. */
    static String text(String value) {
        return value.replace("\\", "\\\\")
                .replace(";", "\\;")
                .replace(",", "\\,")
                .replace("\r\n", "\\n")
                .replace("\n", "\\n")
                .replace("\r", "");
    }

    /** Ligne iCal pliée à 75 octets (RFC 5545 § 3.1), terminée par CRLF. */
    static void line(StringBuilder out, String content) {
        byte[] bytes = content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (bytes.length <= 75) {
            out.append(content).append("\r\n");
            return;
        }
        int used = 0;
        StringBuilder current = new StringBuilder();
        boolean first = true;
        for (int i = 0; i < content.length(); ) {
            int cp = content.codePointAt(i);
            String ch = new String(Character.toChars(cp));
            int size = ch.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            int limit = first ? 75 : 74;
            if (used + size > limit) {
                out.append(current).append("\r\n ");
                current.setLength(0);
                used = 0;
                first = false;
            }
            current.append(ch);
            used += size;
            i += Character.charCount(cp);
        }
        out.append(current).append("\r\n");
    }
}
