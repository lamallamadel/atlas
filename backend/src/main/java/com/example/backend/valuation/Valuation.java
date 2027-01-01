package com.example.backend.valuation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Estimation d'un bien (SF-33, lot 4). Elle garde ce qui a servi au calcul : le bien confirmé par
 * l'agent, les comparables sous leur forme réduite, les corrections et la version des règles
 * (EX-AGT-089). Rien ne la modifie après sa création : relue plus tard, elle est identique.
 *
 * <p>Sous trois comparables, {@code low}, {@code median}, {@code high}, {@code pricePerM2} et
 * {@code reliability} sont {@code null} ensemble ; la base le tient (EX-AGT-083).
 */
@Entity
@Table(name = "valuation")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class Valuation {

    public static final String SUBJECT_ANNONCE = "ANNONCE";
    public static final String SUBJECT_MANDATE_REQUEST = "MANDATE_REQUEST";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "org_id", nullable = false, updatable = false)
    private String orgId;

    /** L'annonce estimée ; null pour l'estimation du bien d'une demande de mandat. */
    @Column(name = "annonce_id", updatable = false)
    private Long annonceId;

    /** Sur quoi porte l'estimation : {@code ANNONCE} ou {@code MANDATE_REQUEST}. */
    @Column(name = "subject_kind", nullable = false, length = 20, updatable = false)
    private String subjectKind = SUBJECT_ANNONCE;

    /**
     * La demande de mandat dont le bien est estimé. Simple identifiant, vidé quand la demande
     * disparaît : l'estimation reste à l'agence (EX-AGT-095).
     */
    @Column(name = "mandate_request_id")
    private Long mandateRequestId;

    @Column(name = "category", updatable = false)
    private String category;

    /** {@code SALE} ou {@code RENT}. */
    @Column(name = "transaction_kind", nullable = false, length = 10, updatable = false)
    private String transaction;

    @Column(name = "city", nullable = false, updatable = false)
    private String city;

    @Column(name = "district", updatable = false)
    private String district;

    @Column(name = "surface", nullable = false, updatable = false)
    private double surface;

    @Enumerated(EnumType.STRING)
    @Column(name = "floor_band", length = 20, updatable = false)
    private ValuationRules.FloorBand floorBand;

    @Column(name = "property_condition", length = 20, updatable = false)
    private String condition;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, length = 10, updatable = false)
    private ValuationRules.Scope scope;

    @Column(name = "comparables_count", nullable = false, updatable = false)
    private int comparablesCount;

    @Column(name = "low", updatable = false)
    private Long low;

    @Column(name = "median", updatable = false)
    private Long median;

    @Column(name = "high", updatable = false)
    private Long high;

    @Column(name = "price_per_m2", updatable = false)
    private Long pricePerM2;

    @Enumerated(EnumType.STRING)
    @Column(name = "reliability", length = 10, updatable = false)
    private ValuationRules.Reliability reliability;

    @Column(name = "rules_version", nullable = false, updatable = false)
    private int rulesVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "corrections", updatable = false)
    private List<Map<String, Object>> corrections;

    /**
     * Comparables gardés. Pour l'annonce d'un autre annonceur : {@code district}, {@code surface},
     * {@code pricePerM2} et rien d'autre (R-AGT-20).
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "comparables", updatable = false)
    private List<Map<String, Object>> comparables;

    /**
     * Argumentaire, écrit une fois avec l'estimation ; null sans chiffre, et pour une estimation
     * d'avant le lot 4.2, dont le texte sans IA se reconstruit à la lecture.
     */
    @Column(name = "pitch", columnDefinition = "TEXT", updatable = false)
    private String pitch;

    @Column(name = "pitch_by_ai", nullable = false, updatable = false)
    private boolean pitchByAi;

    /** Pourquoi le texte d'un modèle a été écarté ; null quand aucun ne l'a été. */
    @Enumerated(EnumType.STRING)
    @Column(name = "pitch_rejection", length = 20, updatable = false)
    private ValuationPitch.Rejection pitchRejection;

    @Column(name = "created_by", updatable = false)
    private String createdBy;

    @Column(name = "created_by_name", updatable = false)
    private String createdByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Valuation() {}

    /**
     * @param subject le bien confirmé : {@code category}, {@code transaction}, {@code city}, {@code
     *     district}, {@code condition}
     */
    @SuppressWarnings("java:S107")
    static Valuation of(
            String orgId,
            ValuationService.Subject subject,
            ValuationRules.Result result,
            List<Map<String, Object>> corrections,
            List<Map<String, Object>> comparables,
            String createdBy,
            String createdByName,
            LocalDateTime now) {
        Valuation v = new Valuation();
        v.orgId = orgId;
        v.category = subject.category();
        v.transaction = subject.rent() ? "RENT" : "SALE";
        v.city = subject.city();
        v.district = subject.district();
        v.surface = subject.surface();
        v.floorBand = subject.floorBand();
        v.condition = subject.condition();
        v.scope = result.scope();
        v.comparablesCount = result.comparables();
        v.low = result.low();
        v.median = result.median();
        v.high = result.high();
        v.pricePerM2 = result.pricePerM2();
        v.reliability = result.reliability();
        v.rulesVersion = ValuationRules.VERSION;
        v.corrections = corrections;
        v.comparables = comparables;
        v.createdBy = createdBy;
        v.createdByName = createdByName;
        v.createdAt = now;
        return v;
    }

    /** L'estimation porte sur une annonce de l'agence. */
    Valuation forAnnonce(Long id) {
        this.annonceId = id;
        this.subjectKind = SUBJECT_ANNONCE;
        this.mandateRequestId = null;
        return this;
    }

    /** L'estimation porte sur le bien d'une demande de mandat, pas sur une annonce. */
    Valuation forMandateRequest(Long requestId) {
        this.annonceId = null;
        this.subjectKind = SUBJECT_MANDATE_REQUEST;
        this.mandateRequestId = requestId;
        return this;
    }

    /** À l'écriture seulement : une estimation gardée ne change plus. */
    Valuation withPitch(String text, boolean byAi, ValuationPitch.Rejection rejection) {
        this.pitch = text;
        this.pitchByAi = byAi;
        this.pitchRejection = rejection;
        return this;
    }

    public Long getId() {
        return id;
    }

    public boolean isOfMandateRequest() {
        return SUBJECT_MANDATE_REQUEST.equals(subjectKind);
    }

    public Long getMandateRequestId() {
        return mandateRequestId;
    }

    public String getOrgId() {
        return orgId;
    }

    public Long getAnnonceId() {
        return annonceId;
    }

    public String getCategory() {
        return category;
    }

    public String getTransaction() {
        return transaction;
    }

    public String getCity() {
        return city;
    }

    public String getDistrict() {
        return district;
    }

    public double getSurface() {
        return surface;
    }

    public ValuationRules.FloorBand getFloorBand() {
        return floorBand;
    }

    public String getCondition() {
        return condition;
    }

    public ValuationRules.Scope getScope() {
        return scope;
    }

    public int getComparablesCount() {
        return comparablesCount;
    }

    public Long getLow() {
        return low;
    }

    public Long getMedian() {
        return median;
    }

    public Long getHigh() {
        return high;
    }

    public Long getPricePerM2() {
        return pricePerM2;
    }

    public ValuationRules.Reliability getReliability() {
        return reliability;
    }

    public int getRulesVersion() {
        return rulesVersion;
    }

    public List<Map<String, Object>> getCorrections() {
        return corrections;
    }

    public List<Map<String, Object>> getComparables() {
        return comparables;
    }

    public String getPitch() {
        return pitch;
    }

    public boolean isPitchByAi() {
        return pitchByAi;
    }

    public ValuationPitch.Rejection getPitchRejection() {
        return pitchRejection;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public String getCreatedByName() {
        return createdByName;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
