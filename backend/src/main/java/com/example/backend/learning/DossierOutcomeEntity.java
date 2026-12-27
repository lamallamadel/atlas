package com.example.backend.learning;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DossierArchive;
import com.example.backend.security.DossierScope;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

/**
 * Issue d'un dossier clos (gagné ou perdu), avec les variables figées à l'horizon d'apprentissage.
 * C'est la donnée dont le modèle de conversion apprend ; une ligne par dossier.
 */
@Entity
@Table(name = "dossier_outcome")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
@SQLRestriction(DossierArchive.CHILD)
public class DossierOutcomeEntity extends BaseEntity {

    public static final String WON = "WON";
    public static final String LOST = "LOST";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dossier_id", nullable = false)
    private Long dossierId;

    @Column(name = "outcome", nullable = false, length = 8)
    private String outcome;

    @Column(name = "reason_code", length = 100)
    private String reasonCode;

    @Column(name = "case_type", length = 64)
    private String caseType;

    @Column(name = "dossier_created_at", nullable = false)
    private LocalDateTime dossierCreatedAt;

    @Column(name = "closed_at", nullable = false)
    private LocalDateTime closedAt;

    @Column(name = "days_to_close", nullable = false)
    private Integer daysToClose;

    @Column(name = "learnable", nullable = false)
    private boolean learnable;

    @Column(name = "feature_version", nullable = false, length = 32)
    private String featureVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "features", columnDefinition = "jsonb")
    private Map<String, Double> features = new HashMap<>();

    public Long getId() {
        return id;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public void setDossierId(Long dossierId) {
        this.dossierId = dossierId;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public void setReasonCode(String reasonCode) {
        this.reasonCode = reasonCode;
    }

    public String getCaseType() {
        return caseType;
    }

    public void setCaseType(String caseType) {
        this.caseType = caseType;
    }

    public LocalDateTime getDossierCreatedAt() {
        return dossierCreatedAt;
    }

    public void setDossierCreatedAt(LocalDateTime dossierCreatedAt) {
        this.dossierCreatedAt = dossierCreatedAt;
    }

    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(LocalDateTime closedAt) {
        this.closedAt = closedAt;
    }

    public Integer getDaysToClose() {
        return daysToClose;
    }

    public void setDaysToClose(Integer daysToClose) {
        this.daysToClose = daysToClose;
    }

    public boolean isLearnable() {
        return learnable;
    }

    public void setLearnable(boolean learnable) {
        this.learnable = learnable;
    }

    public String getFeatureVersion() {
        return featureVersion;
    }

    public void setFeatureVersion(String featureVersion) {
        this.featureVersion = featureVersion;
    }

    public Map<String, Double> getFeatures() {
        return features;
    }

    public void setFeatures(Map<String, Double> features) {
        this.features = features;
    }
}
