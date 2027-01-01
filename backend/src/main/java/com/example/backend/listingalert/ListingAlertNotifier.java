package com.example.backend.listingalert;

import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.security.AgencyRole;
import com.example.backend.service.NotificationService;
import com.example.backend.service.TeamDirectoryService;
import java.util.LinkedHashSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Notification « Alerte de diffusion grave » (SF-33 § 8) : à l'ouverture d'une alerte grave, dans
 * l'application seulement, sans e-mail. Elle va à l'agent de l'annonce et à la direction de
 * l'agence (administrateur et manager). Une alerte de flux n'a pas d'agent : la direction seule,
 * puisqu'un agent ne lit que les alertes de ses annonces (EX-AGT-104).
 *
 * <p>Jamais à « toute l'agence » : un collègue y lirait l'alerte d'une annonce qui n'est pas la
 * sienne. Si l'annuaire ne répond pas, la direction n'est pas connue et seul l'agent est prévenu.
 */
@Component
public class ListingAlertNotifier {

    private static final Logger log = LoggerFactory.getLogger(ListingAlertNotifier.class);

    static final String SUBJECT = "Alerte de diffusion grave";
    static final String LIST_URL = "/pro/annonces?onglet=alertes";

    private static final Set<String> DIRECTION =
            Set.of(AgencyRole.ADMIN.name(), AgencyRole.MANAGER.name());

    private final NotificationService notifications;
    private final TeamDirectoryService team;

    public ListingAlertNotifier(NotificationService notifications, TeamDirectoryService team) {
        this.notifications = notifications;
        this.team = team;
    }

    /** {@code annonce} est {@code null} pour une alerte de flux. */
    void opened(ListingAlert alert, Annonce annonce) {
        if (alert.getSeverity() != ListingAlertSeverity.HIGH) {
            return;
        }
        try {
            String orgId = alert.getOrgId();
            Set<String> to = new LinkedHashSet<>();
            if (annonce != null && known(annonce.getCreatedBy())) {
                to.add(annonce.getCreatedBy());
            }
            TeamDirectoryService.Team members = team.team(orgId);
            if (members.authoritative()) {
                for (TeamMemberResponse m : members.members()) {
                    if (m.enabled() && m.role() != null && DIRECTION.contains(m.role())) {
                        to.add(m.userId());
                    }
                }
            }
            if (to.isEmpty()) {
                log.info(
                        "Alerte de diffusion grave {} de {} : aucun destinataire connu",
                        alert.getId(),
                        orgId);
                return;
            }
            String message = message(alert, annonce);
            String url =
                    annonce == null
                            ? LIST_URL
                            : "/pro/annonces/" + annonce.getId() + "?onglet=alertes";
            for (String userId : to) {
                notifications.createInAppNotification(orgId, null, userId, SUBJECT, message, url);
            }
        } catch (RuntimeException e) {
            // L'alerte est ouverte et se lit à l'écran ; seule la notification manque.
            log.warn(
                    "Notification de l'alerte de diffusion {} non créée : {}",
                    alert.getId(),
                    e.getMessage());
        }
    }

    static String message(ListingAlert alert, Annonce annonce) {
        if (alert.getKind() == ListingAlertKind.FEED_STALE) {
            return label(alert.getPortal())
                    + " n’a pas lu votre flux depuis "
                    + ListingAlertRules.FEED_STALE_HOURS
                    + " heures.";
        }
        String title =
                annonce == null || annonce.getTitle() == null || annonce.getTitle().isBlank()
                        ? "Annonce n° " + alert.getAnnonceId()
                        : "« " + annonce.getTitle().trim() + " »";
        return title + " : ce bien est vendu ou loué et son annonce est encore publiée.";
    }

    static String label(ListingAlertRules.Portal portal) {
        return portal == ListingAlertRules.Portal.MUBAWAB ? "Mubawab" : "Avito";
    }

    private static boolean known(String userId) {
        return userId != null
                && !userId.isBlank()
                && !"system".equals(userId)
                && !"anonymousUser".equals(userId);
    }
}
