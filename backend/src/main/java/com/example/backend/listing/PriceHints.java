package com.example.backend.listing;

import com.example.backend.brain.AnnonceAnalysisService;
import com.example.backend.dto.AnnonceUpdateRequest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceAnalysis;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.LeadActivityRepository;
import com.example.backend.service.AnnonceService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Suggestion de prix d'une annonce publiée, calculée chaque nuit d'après les demandes reçues. Atlas
 * ne change jamais un prix : l'agent accepte ou ignore, et rien n'est reproposé pendant 30 jours.
 */
@Service
public class PriceHints {

    private static final Logger log = LoggerFactory.getLogger(PriceHints.class);

    static final String UP = "UP";
    static final String DOWN = "DOWN";
    static final int PAUSE_DAYS = 30;

    private static final int DOSSIER_WEIGHT = 3;
    private static final long HIGH_WEEK = 15;
    private static final long LOW_MONTH = 3;
    private static final BigDecimal RAISE = new BigDecimal("1.02");

    /** {@code suggested} : prix proposé, vide quand le conseil est d'envisager une baisse. */
    public record PriceHint(String direction, BigDecimal price, BigDecimal suggested) {}

    private final AnnonceRepository annonces;
    private final DossierRepository dossiers;
    private final LeadActivityRepository activities;
    private final AnnonceAnalysisService analyses;
    private final AnnonceService annonceService;
    private final EntityManager em;

    public PriceHints(
            AnnonceRepository annonces,
            DossierRepository dossiers,
            LeadActivityRepository activities,
            AnnonceAnalysisService analyses,
            AnnonceService annonceService,
            EntityManager em) {
        this.annonces = annonces;
        this.dossiers = dossiers;
        this.activities = activities;
        this.analyses = analyses;
        this.annonceService = annonceService;
        this.em = em;
    }

    @Scheduled(cron = "${atlas.price-hints.cron:0 0 2 * * *}")
    public void refresh() {
        for (Annonce a : annonces.findByStatus(AnnonceStatus.PUBLISHED)) {
            try {
                String hint = compute(a);
                AnnonceAnalysis row = em.find(AnnonceAnalysis.class, a.getId());
                if (!Objects.equals(hint, row == null ? null : row.getPriceHint())) {
                    analyses.update(a.getId(), r -> r.setPriceHint(hint));
                }
            } catch (RuntimeException e) {
                log.warn("Suggestion de prix de l'annonce {} en échec", a.getId(), e);
            }
        }
    }

    private String compute(Annonce a) {
        LocalDateTime now = LocalDateTime.now();
        if (interest(a.getId(), now.minusDays(7)) > HIGH_WEEK) {
            return UP;
        }
        // Une annonce récente n'a pas encore eu le temps de recevoir des demandes.
        LocalDateTime month = now.minusDays(30);
        boolean settled = a.getCreatedAt() != null && a.getCreatedAt().isBefore(month);
        return settled && interest(a.getId(), month) < LOW_MONTH ? DOWN : null;
    }

    private long interest(Long id, LocalDateTime since) {
        Long d = dossiers.countByAnnonceIdAndCreatedAtAfter(id, since);
        Long v = activities.countActivitiesByAnnonceIdAndCreatedAtAfter(id, since);
        return (d == null ? 0 : d) * DOSSIER_WEIGHT + (v == null ? 0 : v);
    }

    /** Suggestion à montrer ; rien si l'annonce n'est plus en ligne ou s'il a été répondu. */
    public PriceHint of(Annonce a) {
        AnnonceAnalysis row = em.find(AnnonceAnalysis.class, a.getId());
        if (row == null
                || row.getPriceHint() == null
                || a.getPrice() == null
                || a.getStatus() != AnnonceStatus.PUBLISHED
                || row.getPriceHintAnsweredAt() != null
                        && row.getPriceHintAnsweredAt()
                                .isAfter(LocalDateTime.now().minusDays(PAUSE_DAYS))) {
            return null;
        }
        BigDecimal raised =
                UP.equals(row.getPriceHint())
                        ? a.getPrice().multiply(RAISE).setScale(0, RoundingMode.HALF_UP)
                        : null;
        return new PriceHint(row.getPriceHint(), a.getPrice(), raised);
    }

    /**
     * Réponse de l'agent. {@code price} est le prix affiché qu'il accepte, vide s'il ignore : un
     * prix changé entre-temps par un collègue n'est jamais écrasé.
     */
    @Transactional
    public void answer(Long id, BigDecimal price) {
        Annonce annonce = annonceService.findEntityById(id);
        // Verrou puis relecture : le prix comparé est encore celui de la base à l'écriture. En SQL,
        // car PostgreSQL refuse FOR UPDATE sur la jointure vers annonce_analysis.
        em.createNativeQuery("SELECT id FROM annonce WHERE id = :id FOR UPDATE")
                .setParameter("id", id)
                .getSingleResult();
        em.refresh(annonce);
        PriceHint hint = of(annonce);
        if (hint == null
                || price != null
                        && (hint.suggested() == null || hint.suggested().compareTo(price) != 0)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "PRICE_HINT_CHANGED: cette suggestion n'est plus valable, rechargez la page.");
        }
        if (price != null) {
            AnnonceUpdateRequest change = new AnnonceUpdateRequest();
            change.setPrice(price);
            annonceService.update(id, change);
        }
        analyses.update(id, r -> r.setPriceHintAnsweredAt(LocalDateTime.now()));
    }
}
