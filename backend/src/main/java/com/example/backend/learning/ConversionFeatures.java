package com.example.backend.learning;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.repository.AnnonceRepository;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Variables d'un dossier pour le modèle de conversion, <strong>une seule définition</strong> pour
 * l'entraînement et la prédiction.
 *
 * <p>Les variables décrivent l'état du dossier à un horizon fixe après son arrivée (72 h par
 * défaut) : ce qui s'est passé ensuite, y compris la clôture, n'y entre pas. Un dossier plus jeune
 * que l'horizon n'est pas encore prédictible ; un dossier clos avant l'horizon n'est pas un exemple
 * d'apprentissage.
 *
 * <p>Les variables catégorielles sont codées en indicateurs ({@code source:WEB = 1}) : le service
 * d'apprentissage aligne les colonnes par nom, jamais par position.
 */
@Component
public class ConversionFeatures {

    static final String VERSION_PREFIX = "v2-h";

    /** Actions qui valent premier contact. Le changement de statut n'en est pas un. */
    static final Set<ActivityType> CONTACT_TYPES =
            Set.of(
                    ActivityType.NOTE,
                    ActivityType.APPOINTMENT_CREATED,
                    ActivityType.APPOINTMENT_SCHEDULED,
                    ActivityType.MESSAGE_SENT,
                    ActivityType.CONVERSATION_REPLY,
                    // Appel noté (même sans réponse : la tentative compte comme premier contact).
                    ActivityType.CALL_LOGGED);

    static final String MARKETPLACE_SOURCE = "BOURSE_MANDATS";
    static final int MAX_PHOTOS = 20;

    private final DossierOutcomeRepository queries;
    private final AnnonceRepository annonces;
    private final int horizonHours;

    public ConversionFeatures(
            DossierOutcomeRepository queries,
            AnnonceRepository annonces,
            @Value("${atlas.learning.horizon-hours:72}") int horizonHours) {
        this.queries = queries;
        this.annonces = annonces;
        this.horizonHours = Math.max(1, horizonHours);
    }

    /** Version des variables : change avec leur définition ou avec l'horizon. */
    public String version() {
        return VERSION_PREFIX + horizonHours;
    }

    public int horizonHours() {
        return horizonHours;
    }

    /** Fin de la fenêtre d'observation du dossier. */
    public LocalDateTime horizon(Dossier dossier) {
        return dossier.getCreatedAt().plusHours(horizonHours);
    }

    /** Le dossier a-t-il atteint l'horizon à cet instant ? */
    public boolean observable(Dossier dossier, LocalDateTime at) {
        return dossier.getCreatedAt() != null && !at.isBefore(horizon(dossier));
    }

    /** Variables du dossier à l'horizon (à appeler dans l'organisation du dossier). */
    public Map<String, Double> extract(Dossier dossier) {
        LocalDateTime from = dossier.getCreatedAt();
        LocalDateTime to = horizon(dossier);
        Map<String, Double> f = new TreeMap<>();

        double windowMinutes = horizonHours * 60.0;
        LocalDateTime contact = firstContact(dossier.getId(), from);
        boolean contacted = contact != null && contact.isBefore(to);
        f.put("contacted_in_window", contacted ? 1.0 : 0.0);
        f.put(
                "first_contact_minutes",
                contacted
                        ? (double) Math.round(Duration.between(from, contact).toSeconds() / 60.0)
                        : windowMinutes);

        double inbound = 0;
        double outbound = 0;
        for (Object[] row : queries.countMessagesByDirection(dossier.getId(), from, to)) {
            if (row[0] == MessageDirection.INBOUND) {
                inbound = ((Number) row[1]).doubleValue();
            } else if (row[0] == MessageDirection.OUTBOUND) {
                outbound = ((Number) row[1]).doubleValue();
            }
        }
        f.put("inbound_messages", inbound);
        f.put("outbound_messages", outbound);
        f.put("appointments", (double) queries.countAppointmentsCreated(dossier.getId(), from, to));

        f.put("arrived_off_hours", offHours(from) ? 1.0 : 0.0);
        f.put(
                "marketplace",
                MARKETPLACE_SOURCE.equalsIgnoreCase(dossier.getLeadSource()) ? 1.0 : 0.0);
        if (dossier.getSource() != null) {
            f.put("source:" + dossier.getSource().name(), 1.0);
        }
        if (dossier.getCaseType() != null && !dossier.getCaseType().isBlank()) {
            f.put("case_type:" + dossier.getCaseType().toUpperCase(Locale.ROOT), 1.0);
        }

        Annonce annonce =
                dossier.getAnnonceId() == null
                        ? null
                        : annonces.findById(dossier.getAnnonceId()).orElse(null);
        f.put("has_property", annonce != null ? 1.0 : 0.0);
        f.put(
                "log_price",
                annonce != null && annonce.getPrice() != null && annonce.getPrice().signum() > 0
                        ? round(Math.log1p(annonce.getPrice().doubleValue()))
                        : 0.0);
        f.put(
                "photo_count",
                annonce != null && annonce.getPhotos() != null
                        ? (double) Math.min(MAX_PHOTOS, annonce.getPhotos().size())
                        : 0.0);
        return f;
    }

    private LocalDateTime firstContact(Long dossierId, LocalDateTime from) {
        LocalDateTime message = queries.findFirstOutboundSince(dossierId, from);
        LocalDateTime action = queries.findFirstHumanActionSince(dossierId, CONTACT_TYPES, from);
        if (message == null) {
            return action;
        }
        return action == null || message.isBefore(action) ? message : action;
    }

    /** Arrivée le soir, la nuit ou le week-end (hors 9 h – 19 h, du lundi au samedi). */
    static boolean offHours(LocalDateTime at) {
        int hour = at.getHour();
        return at.getDayOfWeek() == DayOfWeek.SUNDAY || hour < 9 || hour >= 19;
    }

    private static double round(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
