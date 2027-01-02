package com.example.backend.dossiermandate;

import com.example.backend.dto.AnnonceConditions;
import com.example.backend.dto.AnnonceUpdateRequest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.MandateProposalEntity;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.learning.PriceGapCalculator;
import com.example.backend.repository.MandateProposalRepository;
import com.example.backend.service.ActivityService;
import com.example.backend.service.AnnonceService;
import com.example.backend.service.DossierMandateSheetService;
import com.example.backend.service.DossierMandateSheetService.Context;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Prix et conditions d'un mandat (SF-03 EX-CRM-070 à 075).
 *
 * <p>Mandat de vente : l'estimation de l'agence (une fourchette, saisie ici ; à défaut celle de la
 * proposition que le propriétaire a acceptée), la place du prix dans cette fourchette, et l'écart
 * au repère du marché. Cet écart vient du calcul qui nourrit la suggestion « Revoir le prix avec le
 * vendeur » ({@link PriceGapCalculator}, même seuil) : la carte et la suggestion disent le même
 * chiffre (R-CRM-20).
 *
 * <p>Mandat de location : les conditions sont celles de l'annonce ({@link AnnonceConditions}), que
 * lisent déjà le portail, la fiche imprimable et l'appariement. La carte les montre et les modifie
 * sur l'annonce ; rien n'est recopié dans le dossier (R-CRM-22).
 */
@Service
public class DossierMandateTermsService {

    public static final String KIND_SALE = "SALE";
    public static final String KIND_RENT = "RENT";

    static final String CASE_TYPE_RENT = "CRM_MANDATE_RENT";

    /** D'où vient le prix : l'annonce de référence, sinon le prix attendu par le propriétaire. */
    public static final String PRICE_LISTING = "LISTING";

    public static final String PRICE_PROPERTY = "PROPERTY";

    /** D'où vient l'estimation : saisie dans le dossier, sinon la proposition acceptée. */
    public static final String ESTIMATE_DOSSIER = "DOSSIER";

    public static final String ESTIMATE_PROPOSAL = "PROPOSAL";

    public static final String BELOW = "BELOW";
    public static final String WITHIN = "WITHIN";
    public static final String ABOVE = "ABOVE";

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999999.99");

    public static final String FEES_MANDATE = "MANDATE";
    public static final String FEES_DOSSIER = "DOSSIER";
    static final String FEE_PERCENT = "PERCENT";
    static final Set<String> FEE_KINDS = Set.of(FEE_PERCENT, "FLAT");
    static final Set<String> FEE_PAYERS = Set.of("SELLER", "BUYER", "SHARED");

    /** Même plafond que la bourse aux mandats : 10 % au plus. */
    static final BigDecimal MAX_FEE_PERCENT = BigDecimal.TEN;

    /**
     * Prix et positionnement d'un mandat de vente. {@code priceOnHighPercent} : le prix rapporté à
     * l'estimation haute ; {@code gapPercent} : de combien le prix sort de la fourchette, absent
     * quand il y est. {@code marketGap} : écart au prix au m² médian des annonces comparables (0,2
     * = 20 % au-dessus), absent sans repère fiable ; {@code marketWellAbove} : au-delà du seuil de
     * la suggestion.
     */
    public record Pricing(
            BigDecimal estimateLow,
            BigDecimal estimateHigh,
            String estimateSource,
            BigDecimal priceOnHighPercent,
            String position,
            BigDecimal gapPercent,
            Double marketGap,
            boolean marketWellAbove,
            LocalDateTime updatedAt,
            String updatedBy) {}

    /**
     * Conditions de location lues sur l'annonce. {@code editable} : une annonce de location existe
     * et n'est pas archivée. {@code depositAmount} : la caution en dirhams, au loyer de l'annonce.
     */
    public record Conditions(
            boolean editable,
            BigDecimal monthlyCharges,
            Boolean chargesIncluded,
            Integer depositMonths,
            BigDecimal depositAmount,
            Integer minLeaseMonths,
            String availableFrom) {}

    /**
     * Honoraires d'un mandat de vente (EX-CRM-086). {@code source} : {@code MANDATE} quand ce sont
     * ceux du mandat signé sur Atlas, {@code DOSSIER} quand l'agence les a saisis pour un mandat
     * conclu hors d'Atlas, absente tant qu'ils ne sont pas connus. {@code editable} : ils se
     * saisissent ici, parce qu'aucun mandat signé sur Atlas ne les porte.
     */
    public record Fees(
            String commissionKind,
            BigDecimal commissionValue,
            String commissionPayer,
            String source,
            boolean editable,
            LocalDateTime updatedAt,
            String updatedBy) {}

    /**
     * {@code pricing} et {@code fees} pour une vente, {@code conditions} pour une location ; jamais
     * les deux.
     */
    public record Terms(
            Long dossierId,
            String kind,
            BigDecimal price,
            String priceSource,
            String currency,
            Long listingId,
            Pricing pricing,
            Conditions conditions,
            Fees fees) {}

    /**
     * Corps de {@code PUT /api/v1/dossiers/{id}/mandate-terms} : un champ absent est vidé. Vente :
     * {@code estimateLow}, {@code estimateHigh} et, pour un mandat conclu hors d'Atlas, les trois
     * champs des honoraires. Location : les cinq conditions.
     */
    public record Request(
            BigDecimal estimateLow,
            BigDecimal estimateHigh,
            BigDecimal monthlyCharges,
            Boolean chargesIncluded,
            Integer depositMonths,
            Integer minLeaseMonths,
            String availableFrom,
            String commissionKind,
            BigDecimal commissionValue,
            String commissionPayer) {}

    private final DossierMandateSheetService sheets;
    private final DossierMandateEstimateRepository estimates;
    private final DossierMandateFeeRepository fees;
    private final MandateProposalRepository proposals;
    private final PriceGapCalculator priceGaps;
    private final AnnonceService annonces;
    private final ActivityService activities;

    public DossierMandateTermsService(
            DossierMandateSheetService sheets,
            DossierMandateEstimateRepository estimates,
            DossierMandateFeeRepository fees,
            MandateProposalRepository proposals,
            PriceGapCalculator priceGaps,
            AnnonceService annonces,
            ActivityService activities) {
        this.sheets = sheets;
        this.estimates = estimates;
        this.fees = fees;
        this.proposals = proposals;
        this.priceGaps = priceGaps;
        this.annonces = annonces;
        this.activities = activities;
    }

    @Transactional(readOnly = true)
    public Terms read(Long dossierId) {
        return terms(sheets.context(dossierId));
    }

    /** Rejouée, la demande n'écrit rien de plus. */
    @Transactional
    public Terms save(Long dossierId, Request request) {
        if (request == null) {
            throw new IllegalArgumentException("Aucune donnée à enregistrer.");
        }
        Context c = sheets.context(dossierId);
        boolean rent = KIND_RENT.equals(kind(c));
        // Tout est vérifié avant la première écriture : une demande refusée n'écrit rien.
        boolean changed = rent ? saveConditions(c, request) : saveEstimate(c, request);
        boolean feesChanged = !rent && saveFees(c, request);
        String actor = CurrentUser.displayName().orElse("Système");
        // L'historique dit qui a changé quoi ; les montants se lisent sur la carte.
        if (changed) {
            activities.logActivity(
                    dossierId,
                    ActivityType.MANDATE_TERMS_UPDATED,
                    actor
                            + " a mis à jour "
                            + (rent ? "les conditions de location" : "l’estimation de l’agence"),
                    Map.of("section", rent ? "RENT_CONDITIONS" : "ESTIMATE"));
        }
        if (feesChanged) {
            activities.logActivity(
                    dossierId,
                    ActivityType.MANDATE_TERMS_UPDATED,
                    actor + " a mis à jour les honoraires du mandat",
                    Map.of("section", "FEES"));
        }
        return terms(sheets.context(dossierId));
    }

    // ------------------------------------------------------------------ lecture

    private Terms terms(Context c) {
        String kind = kind(c);
        Annonce listing = referenceListing(c);
        PropertyEntity property = c.property();
        BigDecimal price = null;
        String source = null;
        String currency = null;
        if (listing != null && positive(listing.getPrice())) {
            price = listing.getPrice();
            source = PRICE_LISTING;
            currency = listing.getCurrency();
        } else if (property != null && positive(property.getExpectedPrice())) {
            price = property.getExpectedPrice();
            source = PRICE_PROPERTY;
            currency = property.getCurrency();
        }
        Pricing pricing = null;
        Conditions conditions = null;
        Fees fees = null;
        if (KIND_RENT.equals(kind)) {
            conditions = conditions(listing);
        } else {
            fees = fees(c);
            DossierMandateEstimateEntity own =
                    estimates.findByDossierId(c.dossier().getId()).orElse(null);
            Double gap = listing == null ? null : priceGaps.session().gap(listing);
            pricing =
                    own != null
                            ? pricing(
                                    own.getEstimateLow(),
                                    own.getEstimateHigh(),
                                    ESTIMATE_DOSSIER,
                                    price,
                                    gap,
                                    own.getUpdatedAt(),
                                    own.getUpdatedByName())
                            : proposalPricing(c.signed(), price, gap);
        }
        return new Terms(
                c.dossier().getId(),
                kind,
                price,
                source,
                currency == null ? "MAD" : currency,
                listing == null ? null : listing.getId(),
                pricing,
                conditions,
                fees);
    }

    /** Honoraires du mandat signé sur Atlas, sinon ceux que l'agence a saisis dans le dossier. */
    private Fees fees(Context c) {
        MandateEntity signed = c.signed();
        if (signed != null) {
            boolean known =
                    signed.getCommissionKind() != null
                            && signed.getCommissionValue() != null
                            && signed.getCommissionPayer() != null;
            return new Fees(
                    signed.getCommissionKind(),
                    signed.getCommissionValue(),
                    signed.getCommissionPayer(),
                    known ? FEES_MANDATE : null,
                    false,
                    null,
                    null);
        }
        DossierMandateFeeEntity own = fees.findByDossierId(c.dossier().getId()).orElse(null);
        if (own == null) {
            return new Fees(null, null, null, null, true, null, null);
        }
        return new Fees(
                own.getCommissionKind(),
                own.getCommissionValue(),
                own.getCommissionPayer(),
                FEES_DOSSIER,
                true,
                own.getUpdatedAt(),
                own.getUpdatedByName());
    }

    /**
     * Sans estimation saisie dans le dossier : celle de la proposition acceptée, si elle existe.
     */
    private Pricing proposalPricing(MandateEntity signed, BigDecimal price, Double gap) {
        String orgId = TenantContext.getOrgId();
        MandateProposalEntity proposal =
                signed == null || signed.getProposalId() == null
                        ? null
                        : proposals
                                .findById(signed.getProposalId())
                                .filter(p -> orgId != null && orgId.equals(p.getAgencyOrgId()))
                                .orElse(null);
        BigDecimal low = proposal == null ? null : proposal.getEstimateMin();
        BigDecimal high = proposal == null ? null : proposal.getEstimateMax();
        if (!positive(low) && !positive(high)) {
            return pricing(null, null, null, price, gap, null, null);
        }
        // Une seule borne proposée : elle vaut pour les deux.
        low = positive(low) ? low : high;
        high = positive(high) ? high : low;
        if (low.compareTo(high) > 0) {
            BigDecimal swap = low;
            low = high;
            high = swap;
        }
        return pricing(low, high, ESTIMATE_PROPOSAL, price, gap, null, null);
    }

    static Pricing pricing(
            BigDecimal low,
            BigDecimal high,
            String source,
            BigDecimal price,
            Double gap,
            LocalDateTime updatedAt,
            String updatedBy) {
        BigDecimal onHigh = null;
        String position = null;
        BigDecimal out = null;
        if (positive(price) && positive(low) && positive(high)) {
            onHigh = percent(price, high);
            if (price.compareTo(high) > 0) {
                position = ABOVE;
                out = percent(price.subtract(high), high);
            } else if (price.compareTo(low) < 0) {
                position = BELOW;
                out = percent(low.subtract(price), low);
            } else {
                position = WITHIN;
            }
        }
        // Même arrondi que la suggestion « Revoir le prix avec le vendeur ».
        Double market = gap == null ? null : Math.round(gap * 1000) / 1000.0;
        return new Pricing(
                low,
                high,
                source,
                onHigh,
                position,
                out,
                market,
                gap != null && gap > PriceGapCalculator.WELL_ABOVE,
                updatedAt,
                updatedBy);
    }

    static Conditions conditions(Annonce listing) {
        if (listing == null || !AnnonceConditions.appliesTo(listing.getType())) {
            return new Conditions(false, null, null, null, null, null, null);
        }
        Map<String, Object> c =
                AnnonceConditions.displayable(listing.getType(), listing.getRulesJson());
        Integer deposit = c.get(AnnonceConditions.DEPOSIT_MONTHS) instanceof Integer n ? n : null;
        BigDecimal rent = listing.getPrice();
        return new Conditions(
                listing.getStatus() != AnnonceStatus.ARCHIVED,
                c.get(AnnonceConditions.MONTHLY_CHARGES) instanceof BigDecimal m ? m : null,
                c.get(AnnonceConditions.CHARGES_INCLUDED) instanceof Boolean b ? b : null,
                deposit,
                deposit != null && deposit > 0 && positive(rent)
                        ? rent.multiply(BigDecimal.valueOf(deposit))
                        : null,
                c.get(AnnonceConditions.MIN_LEASE_MONTHS) instanceof Integer n ? n : null,
                c.get(AnnonceConditions.AVAILABLE_FROM) instanceof String s ? s : null);
    }

    /**
     * L'annonce sur laquelle se lisent le prix et les conditions : celle du dossier (c'est aussi
     * celle que regarde la suggestion de prix), sinon la première en ligne, sinon la première qui
     * n'est pas archivée.
     */
    static Annonce referenceListing(Context c) {
        if (c.own() != null) {
            return c.own();
        }
        List<Annonce> listings = c.listings();
        return listings.stream()
                .filter(a -> AnnonceStatus.normalize(a.getStatus()) == AnnonceStatus.PUBLISHED)
                .findFirst()
                .orElseGet(
                        () ->
                                listings.stream()
                                        .filter(a -> a.getStatus() != AnnonceStatus.ARCHIVED)
                                        .findFirst()
                                        .orElse(null));
    }

    private static String kind(Context c) {
        return CASE_TYPE_RENT.equals(c.caseType()) ? KIND_RENT : KIND_SALE;
    }

    /** {@code part} sur {@code whole}, en pourcentage à une décimale. */
    static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        return part.multiply(HUNDRED).divide(whole, 1, RoundingMode.HALF_UP);
    }

    private static boolean positive(BigDecimal value) {
        return value != null && value.signum() > 0;
    }

    // ------------------------------------------------------------------ écriture

    /**
     * Honoraires d'un mandat de vente conclu hors d'Atlas. Les trois champs vides : ils sont
     * retirés. Un mandat signé sur Atlas porte les siens, ils ne se saisissent pas ici.
     */
    private boolean saveFees(Context c, Request r) {
        Fee fee = fee(r);
        if (c.signed() != null) {
            if (fee == null) {
                return false;
            }
            throw feesOnAtlas();
        }
        Long dossierId = c.dossier().getId();
        DossierMandateFeeEntity entity = fees.findByDossierId(dossierId).orElse(null);
        if (fee == null) {
            if (entity == null) {
                return false;
            }
            fees.delete(entity);
            fees.flush();
            return true;
        }
        if (entity != null
                && entity.getCommissionKind().equals(fee.kind())
                && entity.getCommissionValue().compareTo(fee.value()) == 0
                && entity.getCommissionPayer().equals(fee.payer())) {
            return false;
        }
        if (entity == null) {
            entity = new DossierMandateFeeEntity(c.dossier().getOrgId(), dossierId);
        }
        entity.setCommissionKind(fee.kind());
        entity.setCommissionValue(fee.value());
        entity.setCommissionPayer(fee.payer());
        entity.setUpdatedByName(CurrentUser.displayName().orElse("Système"));
        fees.saveAndFlush(entity);
        return true;
    }

    private record Fee(String kind, BigDecimal value, String payer) {}

    private static ResponseStatusException feesOnAtlas() {
        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Les honoraires de ce mandat sont ceux du mandat signé sur Atlas : ils ne se"
                        + " modifient pas ici.");
    }

    /** Honoraires demandés, vérifiés ; rien si les trois champs sont vides. */
    private static Fee fee(Request r) {
        if (blank(r.commissionKind())
                && r.commissionValue() == null
                && blank(r.commissionPayer())) {
            return null;
        }
        if (blank(r.commissionKind())
                || r.commissionValue() == null
                || blank(r.commissionPayer())) {
            throw new IllegalArgumentException(
                    "Les honoraires se donnent en entier : un pourcentage ou un forfait, son"
                            + " montant, et qui les paie.");
        }
        String kind = r.commissionKind().trim().toUpperCase();
        String payer = r.commissionPayer().trim().toUpperCase();
        if (!FEE_KINDS.contains(kind)) {
            throw new IllegalArgumentException(
                    "Les honoraires sont un pourcentage du prix ou un forfait.");
        }
        if (!FEE_PAYERS.contains(payer)) {
            throw new IllegalArgumentException(
                    "Les honoraires sont à la charge du vendeur, de l’acquéreur, ou partagés.");
        }
        BigDecimal value = amount("Le montant des honoraires", r.commissionValue());
        if (FEE_PERCENT.equals(kind) && value.compareTo(MAX_FEE_PERCENT) > 0) {
            throw new IllegalArgumentException("Les honoraires ne dépassent pas 10 % du prix.");
        }
        return new Fee(kind, value, payer);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    /** Fourchette vide : l'estimation du dossier est retirée. */
    private boolean saveEstimate(Context c, Request r) {
        // Les honoraires sont vérifiés avant d'écrire l'estimation : une demande refusée n'écrit
        // rien.
        if (fee(r) != null && c.signed() != null) {
            throw feesOnAtlas();
        }
        if (r.monthlyCharges() != null
                || r.chargesIncluded() != null
                || r.depositMonths() != null
                || r.minLeaseMonths() != null
                || (r.availableFrom() != null && !r.availableFrom().isBlank())) {
            throw new IllegalArgumentException(
                    "Un mandat de vente porte une estimation, pas des conditions de location.");
        }
        Long dossierId = c.dossier().getId();
        DossierMandateEstimateEntity entity = estimates.findByDossierId(dossierId).orElse(null);
        if (r.estimateLow() == null && r.estimateHigh() == null) {
            if (entity == null) {
                return false;
            }
            estimates.delete(entity);
            estimates.flush();
            return true;
        }
        if (r.estimateLow() == null || r.estimateHigh() == null) {
            throw new IllegalArgumentException(
                    "L’estimation se donne par une fourchette : une estimation basse et une"
                            + " estimation haute.");
        }
        BigDecimal low = amount("L’estimation basse", r.estimateLow());
        BigDecimal high = amount("L’estimation haute", r.estimateHigh());
        if (low.compareTo(high) > 0) {
            throw new IllegalArgumentException(
                    "L’estimation basse ne peut pas dépasser l’estimation haute.");
        }
        if (entity != null
                && entity.getEstimateLow().compareTo(low) == 0
                && entity.getEstimateHigh().compareTo(high) == 0) {
            return false;
        }
        if (entity == null) {
            entity = new DossierMandateEstimateEntity(c.dossier().getOrgId(), dossierId);
        }
        entity.setEstimateLow(low);
        entity.setEstimateHigh(high);
        entity.setUpdatedByName(CurrentUser.displayName().orElse("Système"));
        estimates.saveAndFlush(entity);
        return true;
    }

    private static BigDecimal amount(String name, BigDecimal value) {
        if (value.signum() <= 0) {
            throw new IllegalArgumentException(name + " doit être un montant positif.");
        }
        BigDecimal rounded = value.setScale(2, RoundingMode.HALF_UP);
        if (rounded.compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException(name + " dépasse le montant accepté.");
        }
        return rounded;
    }

    /** Les conditions s'écrivent sur l'annonce, par le chemin de toute modification d'annonce. */
    private boolean saveConditions(Context c, Request r) {
        if (r.estimateLow() != null || r.estimateHigh() != null) {
            throw new IllegalArgumentException(
                    "Un mandat de location porte des conditions de location, pas une estimation.");
        }
        if (!blank(r.commissionKind())
                || r.commissionValue() != null
                || !blank(r.commissionPayer())) {
            throw new IllegalArgumentException(
                    "Les honoraires se saisissent sur un mandat de vente : le net vendeur ne"
                            + " concerne pas une location.");
        }
        Annonce listing = referenceListing(c);
        if (listing == null || !AnnonceConditions.appliesTo(listing.getType())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Les conditions de location se renseignent sur l’annonce du bien : créez"
                            + " d’abord l’annonce.");
        }
        if (listing.getStatus() == AnnonceStatus.ARCHIVED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "L’annonce du bien est archivée : elle ne se modifie plus.");
        }
        Map<String, Object> current =
                listing.getRulesJson() == null
                        ? new LinkedHashMap<>()
                        : new LinkedHashMap<>(listing.getRulesJson());
        Map<String, Object> wanted = new LinkedHashMap<>(current);
        wanted.put(AnnonceConditions.MONTHLY_CHARGES, r.monthlyCharges());
        wanted.put(AnnonceConditions.CHARGES_INCLUDED, r.chargesIncluded());
        wanted.put(AnnonceConditions.DEPOSIT_MONTHS, r.depositMonths());
        wanted.put(AnnonceConditions.MIN_LEASE_MONTHS, r.minLeaseMonths());
        wanted.put(
                AnnonceConditions.AVAILABLE_FROM,
                r.availableFrom() == null || r.availableFrom().isBlank()
                        ? null
                        : r.availableFrom().trim());
        // 400 CONDITIONS_INVALID sur une valeur hors bornes ; les clés vidées sont retirées.
        Map<String, Object> checked = AnnonceConditions.validate(wanted);
        if (same(current, checked)) {
            return false;
        }
        AnnonceUpdateRequest update = new AnnonceUpdateRequest();
        update.setRulesJson(checked);
        annonces.update(listing.getId(), update);
        return true;
    }

    /** Compare par valeur : 500 et 500.00 sont les mêmes charges. */
    private static boolean same(Map<String, Object> a, Map<String, Object> b) {
        if (!a.keySet().equals(b.keySet())) {
            return false;
        }
        for (Map.Entry<String, Object> e : a.entrySet()) {
            Object x = e.getValue();
            Object y = b.get(e.getKey());
            boolean equal =
                    x instanceof Number n && y instanceof Number m
                            ? new BigDecimal(n.toString()).compareTo(new BigDecimal(m.toString()))
                                    == 0
                            : java.util.Objects.equals(x, y);
            if (!equal) {
                return false;
            }
        }
        return true;
    }
}
