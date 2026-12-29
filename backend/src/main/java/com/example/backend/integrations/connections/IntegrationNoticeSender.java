package com.example.backend.integrations.connections;

import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.owner.PlatformAlert;
import com.example.backend.owner.PlatformAlertSender;
import com.example.backend.security.AgencyRole;
import com.example.backend.service.NotificationService;
import com.example.backend.service.TeamDirectoryService;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envoie les {@link IntegrationNotice} : notification dans l'espace Pro et, pour une connexion à
 * reconnecter, un e-mail de service (sans consentement, SF-15 § 10). Une notification manquée ne
 * change rien à l'état de la connexion.
 */
@Component
public class IntegrationNoticeSender {

    private static final Logger log = LoggerFactory.getLogger(IntegrationNoticeSender.class);
    static final String SETTINGS_PATH = "/pro/parametres/integrations";

    private final TeamDirectoryService team;
    private final NotificationService notifications;
    private final PlatformAlertSender mail;
    private final String publicBaseUrl;

    public IntegrationNoticeSender(
            TeamDirectoryService team,
            NotificationService notifications,
            PlatformAlertSender mail,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl) {
        this.team = team;
        this.notifications = notifications;
        this.mail = mail;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onNotice(IntegrationNotice notice) {
        try {
            send(notice);
        } catch (RuntimeException e) {
            log.warn(
                    "Avis d'intégration {} non envoyé (agence {}) : {}",
                    notice.kind(),
                    notice.orgId(),
                    e.getMessage());
        }
    }

    /** Renvoie le nombre de destinataires prévenus. */
    int send(IntegrationNotice notice) {
        String app = IntegrationApps.label(notice.provider(), notice.product());
        String subject = subject(notice.kind(), app);
        String message = message(notice, app);
        String path = SETTINGS_PATH + (notice.userId() == null ? "?onglet=agence" : "?onglet=moi");
        List<TeamMemberResponse> recipients = recipients(notice);
        for (TeamMemberResponse m : recipients) {
            notifications.createInAppNotification(
                    notice.orgId(), null, m.userId(), subject, message, path);
            if (byMail(notice.kind()) && m.email() != null && !m.email().isBlank()) {
                mail.send(
                        new PlatformAlert(
                                PlatformAlert.Audience.AGENCY,
                                null,
                                m.email(),
                                message,
                                "Atlas Pro : " + subject,
                                null,
                                publicBaseUrl + path,
                                false,
                                true));
            }
        }
        return recipients.size();
    }

    /** Les avis qui partent aussi par e-mail (SF-15 § 10, R-INT-02). */
    static boolean byMail(IntegrationNotice.Kind kind) {
        return kind == IntegrationNotice.Kind.RECONNECT
                || kind == IntegrationNotice.Kind.LINKER_LEFT;
    }

    private List<TeamMemberResponse> recipients(IntegrationNotice notice) {
        List<TeamMemberResponse> members = team.team(notice.orgId()).members();
        if (notice.userId() != null) {
            TeamMemberResponse found =
                    members.stream()
                            .filter(m -> notice.userId().equals(m.userId()))
                            .findFirst()
                            .orElse(new TeamMemberResponse(notice.userId(), null, null));
            return List.of(found);
        }
        return members.stream()
                .filter(TeamMemberResponse::enabled)
                .filter(m -> AgencyRole.ADMIN.name().equals(m.role()))
                .toList();
    }

    static String subject(IntegrationNotice.Kind kind, String app) {
        return switch (kind) {
            case RECONNECT -> app + " est à reconnecter";
            case DELAYED -> "Synchronisation de " + app + " en retard";
            case FORBIDDEN -> app + " a été déconnecté";
            case LINKER_LEFT -> app + " de l'agence est à relier avec un autre compte";
        };
    }

    static String message(IntegrationNotice notice, String app) {
        boolean agency = notice.userId() == null;
        return switch (notice.kind()) {
            case RECONNECT ->
                    (agency ? "Le compte " + app + " de l'agence" : "Votre compte " + app)
                            + " n'autorise plus Atlas : plus rien n'est synchronisé. Reconnectez-le"
                            + " depuis Paramètres → Intégrations.";
            case DELAYED ->
                    app
                            + " ne répond pas normalement depuis plus de 24 heures. Atlas réessaie"
                            + " seul ; rien n'est perdu.";
            case FORBIDDEN ->
                    "Votre agence n'autorise plus "
                            + app
                            + " : votre connexion a été fermée. Ce qui était déjà rattaché aux"
                            + " dossiers reste en place.";
            case LINKER_LEFT ->
                    "Le compte "
                            + app
                            + " de l'agence avait été relié par un membre qui a quitté l'agence. Il"
                            + " fonctionne toujours. Pour ne plus dépendre de ce compte, reliez "
                            + app
                            + " avec le compte d'un membre actuel depuis Paramètres → Intégrations.";
        };
    }
}
