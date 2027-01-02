package com.example.backend.portal.assistant;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Compteur du jour de l'assistant du portail (SF-33, EX-AGT-040) : fenêtres ouvertes et visiteurs
 * transmis, par organisation. Le jour est celui du Maroc. Rien de personnel n'est gardé.
 *
 * <p>Le plafond est tenu par la base : la fenêtre n'est comptée que si le compteur du jour est
 * encore sous le plafond, dans la même requête. Deux ouvertures simultanées au bord du plafond n'en
 * laissent passer qu'une.
 *
 * <p>La toute première ligne d'un jour peut être créée deux fois en même temps : la seconde
 * écriture est refusée par la contrainte d'unicité, et l'appelant rejoue l'appel (voir {@link
 * PortalAssistantController}).
 */
@Service
public class PortalAssistantDays {

    static final ZoneId MOROCCO = ZoneId.of("Africa/Casablanca");

    /** Chiffres d'une carte de l'écran Agents IA : les 7 derniers jours, aujourd'hui compris. */
    public static final int FIGURE_DAYS = 7;

    public record Week(long conversations, long handoffs) {}

    private final PortalAssistantDayRepository days;
    private volatile Clock clock = Clock.system(MOROCCO);

    public PortalAssistantDays(PortalAssistantDayRepository days) {
        this.days = days;
    }

    /** Pour les tests : le jour change sans attendre minuit. */
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.system(MOROCCO) : clock.withZone(MOROCCO);
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Le plafond du jour est atteint : la fenêtre n'est plus proposée. */
    @Transactional(readOnly = true)
    public boolean reached(String orgId, int cap) {
        if (cap <= 0) {
            return true;
        }
        Integer opened = days.conversations(orgId, today());
        return opened != null && opened >= cap;
    }

    /**
     * Compte l'ouverture d'une fenêtre ; faux si le plafond du jour est atteint, rien n'est écrit.
     */
    @Transactional
    public boolean open(String orgId, int cap) {
        LocalDate day = today();
        row(orgId, day);
        return days.openOne(orgId, day, cap, LocalDateTime.now()) == 1;
    }

    /** Compte un visiteur transmis à cette organisation. */
    @Transactional
    public void handoff(String orgId) {
        LocalDate day = today();
        row(orgId, day);
        days.handoffOne(orgId, day, LocalDateTime.now());
    }

    /** Fenêtres ouvertes et visiteurs transmis sur 7 jours glissants. */
    @Transactional(readOnly = true)
    public Week week(String orgId) {
        LocalDate to = today();
        LocalDate from = to.minusDays(FIGURE_DAYS - 1L);
        return new Week(
                days.conversationsBetween(orgId, from, to), days.handoffsBetween(orgId, from, to));
    }

    /**
     * Fenêtres ouvertes et visiteurs transmis de chaque organisation sur {@code days} jours
     * glissants, aujourd'hui compris : la table des volumes de la console (EX-AGT-112). Réservé à
     * l'équipe Atlas, qui n'y lit que des nombres.
     */
    @Transactional(readOnly = true)
    public Map<String, Week> period(int days) {
        LocalDate to = today();
        return this.days.sums(to.minusDays(Math.max(1, days) - 1L), to).stream()
                .collect(
                        Collectors.toMap(
                                PortalAssistantDayRepository.Sum::getOrgId,
                                s -> new Week(s.getConversations(), s.getHandoffs()),
                                (a, b) -> a));
    }

    private void row(String orgId, LocalDate day) {
        if (!days.existsByOrgIdAndDay(orgId, day)) {
            days.saveAndFlush(new PortalAssistantDayEntity(orgId, day));
        }
    }
}
