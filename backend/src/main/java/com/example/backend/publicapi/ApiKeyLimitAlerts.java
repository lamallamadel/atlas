package com.example.backend.publicapi;

import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.service.NotificationService;
import com.example.backend.service.TeamDirectoryService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Prévient les administrateurs quand une clé d'API atteint 80 % de sa limite dans la minute (SF-20,
 * § 10) : une notification dans l'application, une fois par clé et par jour au plus.
 *
 * <p>Le « déjà prévenu aujourd'hui » est gardé en mémoire : après un redémarrage, ou avec plusieurs
 * instances, un administrateur peut recevoir le même avis une fois de plus dans la journée.
 */
@Component
public class ApiKeyLimitAlerts {

    private static final Logger log = LoggerFactory.getLogger(ApiKeyLimitAlerts.class);
    static final String PATH = "/pro/parametres/api";

    private final TeamDirectoryService team;
    private final NotificationService notifications;
    private final Map<Long, LocalDate> warned = new ConcurrentHashMap<>();
    private Clock clock = Clock.systemDefaultZone();

    public ApiKeyLimitAlerts(TeamDirectoryService team, NotificationService notifications) {
        this.team = team;
        this.notifications = notifications;
    }

    @Autowired(required = false)
    void setClock(Clock clock) {
        this.clock = clock;
    }

    /** Vrai si l'appel vient de faire passer la clé sous 20 % de reste. */
    public static boolean crossesWarning(long remaining, int limit) {
        long threshold = limit - (long) Math.ceil(limit * 0.8);
        return remaining == threshold;
    }

    /** Une notification par administrateur, au plus une fois par clé et par jour. */
    @Transactional
    public int warn(String orgId, Long keyId, String keyName, int limit) {
        LocalDate today = LocalDate.now(clock);
        if (today.equals(warned.put(keyId, today))) {
            return 0;
        }
        int sent = 0;
        String subject = "Clé d'API proche de sa limite";
        String message =
                "La clé « "
                        + keyName
                        + " » a utilisé 80 % de ses "
                        + limit
                        + " requêtes par minute. Au-delà, les appels sont refusés (429) jusqu'à la"
                        + " minute suivante.";
        for (TeamMemberResponse m : team.team(orgId).members()) {
            if (m.enabled() && "ADMIN".equals(m.role())) {
                notifications.createInAppNotification(
                        orgId, null, m.userId(), subject, message, PATH);
                sent++;
            }
        }
        if (sent == 0) {
            log.info(
                    "Clé d'API {} de {} proche de sa limite : aucun administrateur connu",
                    keyId,
                    orgId);
        }
        return sent;
    }

    /** Pour les tests : oublie les avis déjà envoyés. */
    void reset() {
        warned.clear();
    }
}
