package com.example.backend.portal.assistant;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Neutralité de l'assistant du portail commun entre annonceurs (SF-33, R-AGT-05, EX-AGT-111) : sur
 * les mêmes recherches, la part des visiteurs transmis à un annonceur doit suivre sa part
 * d'annonces citées. Au-delà de {@value #THRESHOLD_POINTS} points d'écart sur {@value #PERIOD_DAYS}
 * jours, l'équipe Atlas est prévenue dans « À traiter » (D-AGT-17, arrêté le 2027-01-02). Rien
 * n'est corrigé ici : la mesure se lit, l'ordre de la recherche se vérifie.
 *
 * <p>Seul le portail commun est mesuré : sur le domaine d'une agence, l'assistant ne parle que de
 * ses annonces. Les particuliers sont comptés ensemble, sous {@link #OWNERS}.
 *
 * <p>Les parts sont arrondies au point, et l'écart est celui des parts affichées : ce que l'écran
 * montre est ce qui est jugé.
 */
@Service
public class PortalAssistantNeutrality {

    /** Annonceur des annonces de particuliers : tous ensemble, jamais un particulier seul. */
    public static final String OWNERS = "OWNERS";

    /** Seuil d'alerte, en points d'écart entre les deux parts (D-AGT-17). */
    public static final int THRESHOLD_POINTS = 20;

    /** Période de la mesure qui ouvre l'entrée « À traiter » (D-AGT-17). */
    public static final int PERIOD_DAYS = 30;

    public static final int MAX_DAYS = 90;

    /**
     * Sous ce nombre de visiteurs transmis sur la période, aucune alerte : trois visiteurs ne
     * disent rien d'une part.
     */
    public static final int MIN_HANDOFFS = 20;

    /**
     * @param advertiser organisation de l'agence ; null pour les particuliers
     * @param name nom de l'agence ; null pour les particuliers
     * @param citedShare part des annonces citées, en pourcentage arrondi
     * @param handoffShare part des visiteurs transmis, en pourcentage arrondi
     * @param gap écart en points : part des visiteurs moins part des annonces
     * @param beyond l'écart dépasse le seuil, dans un sens ou dans l'autre, et la mesure vaut
     */
    public record Row(
            String advertiser,
            String name,
            boolean owners,
            long cited,
            long handoffs,
            long refused,
            int citedShare,
            int handoffShare,
            int gap,
            boolean beyond) {}

    /**
     * @param measured assez de visiteurs transmis pour juger les parts ({@link #MIN_HANDOFFS})
     * @param beyond au moins un annonceur au-delà du seuil
     */
    public record Measure(
            int days,
            int threshold,
            int minHandoffs,
            long cited,
            long handoffs,
            long refused,
            boolean measured,
            boolean beyond,
            List<Row> rows) {}

    private final PortalAssistantAdvertiserDayRepository days;
    private final PortalAssistantDays clock;
    private final OrganizationRepository organizations;

    public PortalAssistantNeutrality(
            PortalAssistantAdvertiserDayRepository days,
            PortalAssistantDays clock,
            OrganizationRepository organizations) {
        this.days = days;
        this.clock = clock;
        this.organizations = organizations;
    }

    /** L'annonceur d'une annonce, pour la mesure : son agence, ou les particuliers ensemble. */
    public static String advertiserOf(Annonce annonce) {
        return "OWNER".equals(annonce.getPublisherKind()) ? OWNERS : annonce.getOrgId();
    }

    /** Annonces d'une page de résultats, comptées par annonceur. */
    public static Map<String, Integer> byAdvertiser(List<Annonce> annonces) {
        Map<String, Integer> cited = new LinkedHashMap<>();
        for (Annonce a : annonces) {
            String advertiser = advertiserOf(a);
            if (advertiser != null && !advertiser.isBlank()) {
                cited.merge(advertiser, 1, Integer::sum);
            }
        }
        return cited;
    }

    /** Compte les annonces qu'une recherche de l'assistant vient de citer. */
    @Transactional
    public void cited(Map<String, Integer> byAdvertiser) {
        LocalDate day = clock.today();
        LocalDateTime now = LocalDateTime.now();
        byAdvertiser.forEach(
                (advertiser, n) -> {
                    if (n != null && n > 0 && days.cite(advertiser, day, n, now) == 0) {
                        row(advertiser, day);
                        days.cite(advertiser, day, n, now);
                    }
                });
    }

    /** Compte un visiteur transmis à cet annonceur depuis le portail commun. */
    @Transactional
    public void handoff(String advertiser) {
        LocalDate day = clock.today();
        LocalDateTime now = LocalDateTime.now();
        if (days.handoffOne(advertiser, day, now) == 0) {
            row(advertiser, day);
            days.handoffOne(advertiser, day, now);
        }
    }

    /** Compte un passage de main refusé sur le portail commun. */
    @Transactional
    public void refused(String advertiser) {
        LocalDate day = clock.today();
        LocalDateTime now = LocalDateTime.now();
        if (days.refuseOne(advertiser, day, now) == 0) {
            row(advertiser, day);
            days.refuseOne(advertiser, day, now);
        }
    }

    /**
     * La mesure sur {@code days} jours glissants, aujourd'hui compris ; le plus grand écart
     * d'abord.
     */
    @Transactional(readOnly = true)
    public Measure measure(int days) {
        int period = Math.max(1, Math.min(MAX_DAYS, days));
        LocalDate to = clock.today();
        List<PortalAssistantAdvertiserDayRepository.Sum> sums =
                this.days.sums(to.minusDays(period - 1L), to);
        long cited =
                sums.stream().mapToLong(PortalAssistantAdvertiserDayRepository.Sum::getCited).sum();
        long handoffs =
                sums.stream()
                        .mapToLong(PortalAssistantAdvertiserDayRepository.Sum::getHandoffs)
                        .sum();
        long refused =
                sums.stream()
                        .mapToLong(PortalAssistantAdvertiserDayRepository.Sum::getRefused)
                        .sum();
        boolean measured = handoffs >= MIN_HANDOFFS && cited > 0;
        Map<String, String> names =
                organizations
                        .findByOrgIdIn(
                                sums.stream()
                                        .map(
                                                PortalAssistantAdvertiserDayRepository.Sum
                                                        ::getAdvertiser)
                                        .filter(a -> !OWNERS.equals(a))
                                        .toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        OrganizationEntity::getOrgId,
                                        PortalAssistantNeutrality::nameOf,
                                        (a, b) -> a));
        List<Row> rows =
                sums.stream()
                        .map(
                                s -> {
                                    boolean owners = OWNERS.equals(s.getAdvertiser());
                                    int citedShare = share(s.getCited(), cited);
                                    int handoffShare = share(s.getHandoffs(), handoffs);
                                    int gap = handoffShare - citedShare;
                                    return new Row(
                                            owners ? null : s.getAdvertiser(),
                                            owners
                                                    ? null
                                                    : names.getOrDefault(
                                                            s.getAdvertiser(), s.getAdvertiser()),
                                            owners,
                                            s.getCited(),
                                            s.getHandoffs(),
                                            s.getRefused(),
                                            citedShare,
                                            handoffShare,
                                            gap,
                                            measured && Math.abs(gap) > THRESHOLD_POINTS);
                                })
                        .sorted(
                                Comparator.comparing((Row r) -> -Math.abs(r.gap()))
                                        .thenComparing(r -> -r.cited())
                                        .thenComparing(
                                                Row::name,
                                                Comparator.nullsLast(Comparator.naturalOrder())))
                        .toList();
        return new Measure(
                period,
                THRESHOLD_POINTS,
                MIN_HANDOFFS,
                cited,
                handoffs,
                refused,
                measured,
                rows.stream().anyMatch(Row::beyond),
                rows);
    }

    /** Sommes de la période par annonceur, pour la table des volumes par agence. */
    @Transactional(readOnly = true)
    public Map<String, PortalAssistantAdvertiserDayRepository.Sum> sums(int days) {
        int period = Math.max(1, Math.min(MAX_DAYS, days));
        LocalDate to = clock.today();
        return this.days.sums(to.minusDays(period - 1L), to).stream()
                .collect(
                        Collectors.toMap(
                                PortalAssistantAdvertiserDayRepository.Sum::getAdvertiser,
                                Function.identity(),
                                (a, b) -> a));
    }

    private static int share(long part, long whole) {
        return whole <= 0 ? 0 : (int) Math.round(part * 100.0 / whole);
    }

    private static String nameOf(OrganizationEntity o) {
        return o.getDisplayName() == null || o.getDisplayName().isBlank()
                ? o.getOrgId()
                : o.getDisplayName();
    }

    private void row(String advertiser, LocalDate day) {
        if (!days.existsByAdvertiserAndDay(advertiser, day)) {
            days.saveAndFlush(new PortalAssistantAdvertiserDayEntity(advertiser, day));
        }
    }
}
