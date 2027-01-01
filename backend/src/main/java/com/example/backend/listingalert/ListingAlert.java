package com.example.backend.listingalert;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Map;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Alerte de diffusion d'une annonce (SF-33, lot 3). Elle dit ce qu'un contrôle a relevé et ne
 * touche jamais à l'annonce (EX-AGT-103).
 *
 * <p>{@code openSlot} vaut 1 tant que l'alerte est ouverte et {@code null} ensuite : avec la
 * contrainte d'unicité {@code (annonce_id, kind, open_slot)}, la base refuse une seconde alerte
 * ouverte de la même nature sur la même annonce.
 *
 * <p>L'alerte « flux non lu » porte sur le flux d'un portail et non sur une annonce : {@code
 * annonceId} est alors {@code null} et {@code portal} dit lequel. Une seule est ouverte par agence
 * et par portail, par la clé {@code (org_id, portal, kind, open_slot)}.
 */
@Entity
@Table(name = "listing_alert")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class ListingAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "org_id", nullable = false)
    private String orgId;

    /** {@code null} pour une alerte de flux. */
    @Column(name = "annonce_id")
    private Long annonceId;

    /** Portail du flux, pour une alerte de flux seulement. */
    @Enumerated(EnumType.STRING)
    @Column(name = "portal", length = 16)
    private ListingAlertRules.Portal portal;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 30)
    private ListingAlertKind kind;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 10)
    private ListingAlertSeverity severity;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private ListingAlertStatus status;

    @Column(name = "open_slot")
    private Short openSlot;

    /**
     * Résumé de ce qui a été relevé : une alerte ignorée ne revient pas tant qu'il ne change pas.
     */
    @Column(name = "signature", nullable = false, length = 500)
    private String signature;

    /** Valeurs relevées, dont l'écran tire sa phrase (nombre de photos, fourchette…). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "detail")
    private Map<String, Object> detail;

    @Column(name = "ignore_reason", length = 300)
    private String ignoreReason;

    @Column(name = "detected_at", nullable = false)
    private LocalDateTime detectedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    /** Membre qui a ignoré l'alerte ; {@code null} quand un contrôle l'a close. */
    @Column(name = "closed_by")
    private String closedBy;

    /** Son nom au moment du geste : l'alerte le dit encore si le compte disparaît. */
    @Column(name = "closed_by_name")
    private String closedByName;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected ListingAlert() {}

    static ListingAlert open(String orgId, Long annonceId, ListingAlertRules.Finding finding) {
        ListingAlert a = opened(orgId, finding);
        a.annonceId = annonceId;
        return a;
    }

    /** Alerte sur le flux d'un portail : aucune annonce. */
    static ListingAlert openOnFeed(
            String orgId, ListingAlertRules.Portal portal, ListingAlertRules.Finding finding) {
        ListingAlert a = opened(orgId, finding);
        a.portal = portal;
        return a;
    }

    private static ListingAlert opened(String orgId, ListingAlertRules.Finding finding) {
        ListingAlert a = new ListingAlert();
        LocalDateTime now = LocalDateTime.now();
        a.orgId = orgId;
        a.kind = finding.kind();
        a.severity = finding.kind().severity();
        a.status = ListingAlertStatus.OPEN;
        a.openSlot = 1;
        a.signature = finding.signature();
        a.detail = finding.detail();
        a.detectedAt = now;
        a.createdAt = now;
        a.updatedAt = now;
        return a;
    }

    /** Le contrôle retrouve la cause avec d'autres valeurs : l'alerte reste la même, à jour. */
    void refresh(ListingAlertRules.Finding finding) {
        signature = finding.signature();
        detail = finding.detail();
        updatedAt = LocalDateTime.now();
    }

    /** Le contrôle ne retrouve plus la cause. */
    void fixed() {
        close(ListingAlertStatus.FIXED);
    }

    void ignored(String reason, String userId, String userName) {
        close(ListingAlertStatus.IGNORED);
        ignoreReason = reason;
        closedBy = userId;
        closedByName = userName;
    }

    private void close(ListingAlertStatus to) {
        LocalDateTime now = LocalDateTime.now();
        status = to;
        openSlot = null;
        closedAt = now;
        updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public String getOrgId() {
        return orgId;
    }

    public Long getAnnonceId() {
        return annonceId;
    }

    public ListingAlertRules.Portal getPortal() {
        return portal;
    }

    public ListingAlertKind getKind() {
        return kind;
    }

    public ListingAlertSeverity getSeverity() {
        return severity;
    }

    public ListingAlertStatus getStatus() {
        return status;
    }

    public String getSignature() {
        return signature;
    }

    public Map<String, Object> getDetail() {
        return detail;
    }

    public String getIgnoreReason() {
        return ignoreReason;
    }

    public LocalDateTime getDetectedAt() {
        return detectedAt;
    }

    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    public String getClosedBy() {
        return closedBy;
    }

    public String getClosedByName() {
        return closedByName;
    }
}
