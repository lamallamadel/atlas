package com.example.backend.meetings;

import com.example.backend.service.NotificationService;
import com.example.backend.util.CurrentUser;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Ce que les membres apprennent d'une réunion, dans l'application seulement (SF-32 § 10). Écrit
 * dans la transaction de l'action : rien n'est annoncé si elle échoue. L'auteur d'une action n'est
 * jamais prévenu de sa propre action.
 */
@Component
class MeetingNotices {

    private static final DateTimeFormatter WHEN =
            DateTimeFormatter.ofPattern("EEEE d MMMM 'à' HH'h'mm", Locale.FRENCH);
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH'h'mm");

    private final NotificationService notifications;

    MeetingNotices(NotificationService notifications) {
        this.notifications = notifications;
    }

    void invited(Meeting m, Collection<String> who) {
        tell(m, who, "Invitation à une réunion", quoted(m) + ", " + WHEN.format(m.getStartTime()));
    }

    /** Une seule annonce pour toute la série. */
    void invitedWeekly(Meeting first, Collection<String> who, int times) {
        tell(
                first,
                who,
                "Invitation à une réunion",
                quoted(first)
                        + ", chaque semaine pendant "
                        + times
                        + " semaines à partir du "
                        + WHEN.format(first.getStartTime()));
    }

    void startedNow(Meeting m, Collection<String> who) {
        tell(m, who, "Réunion instantanée", quoted(m) + " commence maintenant");
    }

    /** L'hôte n'a pas à répondre à sa propre réunion. */
    void moved(Meeting m, Collection<String> who) {
        String when = quoted(m) + " a maintenant lieu " + WHEN.format(m.getStartTime());
        for (String member : who) {
            tell(
                    m,
                    List.of(member),
                    "Réunion déplacée",
                    member.equals(m.getHostId())
                            ? when
                            : when + ". Répondez de nouveau à l'invitation");
        }
    }

    void newEnd(Meeting m, Collection<String> who) {
        tell(
                m,
                who,
                "Nouvelle heure de fin",
                quoted(m) + " se termine maintenant à " + HOUR.format(m.getEndTime()));
    }

    void cancelled(Meeting m, Collection<String> who) {
        tell(
                m,
                who,
                "Réunion annulée",
                quoted(m) + ", " + WHEN.format(m.getStartTime()) + ", n'aura pas lieu");
    }

    /** Sans lien : la réunion n'est plus lisible pour eux. */
    void removed(Meeting m, Collection<String> who) {
        send(
                m,
                who,
                "Vous n'êtes plus invité",
                quoted(m) + ", " + WHEN.format(m.getStartTime()),
                "/pro/reunions");
    }

    void declined(Meeting m, String name) {
        tell(
                m,
                List.of(m.getHostId()),
                "Invitation déclinée",
                name + " ne viendra pas à " + quoted(m));
    }

    /** Après avoir décliné : l'hôte le croyait absent. */
    void back(Meeting m, String name) {
        tell(
                m,
                List.of(m.getHostId()),
                "Invitation finalement acceptée",
                name + " viendra à " + quoted(m));
    }

    void soon(Meeting m, Collection<String> who) {
        tell(m, who, "Réunion à " + HOUR.format(m.getStartTime()), quoted(m) + " va commencer");
    }

    private void tell(Meeting m, Collection<String> who, String subject, String message) {
        send(m, who, subject, message, "/pro/reunions/" + m.getId());
    }

    private void send(
            Meeting m, Collection<String> who, String subject, String message, String url) {
        String author = CurrentUser.id().orElse(null);
        for (String member : who) {
            if (!member.equals(author)) {
                notifications.createInAppNotification(
                        m.getOrgId(), null, member, subject, message + ".", url);
            }
        }
    }

    private static String quoted(Meeting m) {
        return "« " + m.getTitle() + " »";
    }
}
