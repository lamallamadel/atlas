package com.example.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Résultats d'analyse d'une annonce (score, fraude, doublon, photos), vus par les traitements qui
 * les écrivent. {@link Annonce} lit la même table ; l'écriture passe par {@code
 * AnnonceAnalysisService}, qui ne touche pas à la fiche de l'agent.
 */
@Entity
@Table(name = "annonce_analysis")
public class AnnonceAnalysis {

    @Id
    @Column(name = "annonce_id")
    private Long annonceId;

    @Column(name = "ai_score")
    private Integer aiScore;

    @Column(name = "ai_score_details", columnDefinition = "TEXT")
    private String aiScoreDetails;

    @Column(name = "fraud_score")
    private Integer fraudScore;

    @Column(name = "fraud_statut", length = 20)
    private String fraudStatut;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "fraud_alertes")
    private List<String> fraudAlertes;

    @Column(name = "duplicate_of_id")
    private Long duplicateOfId;

    @Column(name = "duplicate_similarity")
    private Double duplicateSimilarity;

    @Column(name = "duplicate_statut", length = 20)
    private String duplicateStatut;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "ai_vision_result")
    private Map<String, Object> aiVisionResult;

    @Column(name = "ai_vision_updated_at")
    private LocalDateTime aiVisionUpdatedAt;

    @Column(name = "to_check")
    private Boolean toCheck;

    /** Suggestion de prix de la nuit : {@code UP}, {@code DOWN} ou rien. */
    @Column(name = "price_hint", length = 8)
    private String priceHint;

    @Column(name = "price_hint_answered_at")
    private LocalDateTime priceHintAnsweredAt;

    protected AnnonceAnalysis() {}

    public AnnonceAnalysis(Long annonceId) {
        this.annonceId = annonceId;
    }

    public void setScore(Integer score) {
        this.aiScore = score;
    }

    public void setScoreDetails(String details) {
        this.aiScoreDetails = details;
    }

    public void setFraud(Integer score, String statut, List<String> alertes) {
        this.fraudScore = score;
        this.fraudStatut = statut;
        this.fraudAlertes = alertes;
    }

    public void setDuplicate(Long otherId, Double similarity, String statut) {
        this.duplicateOfId = otherId;
        this.duplicateSimilarity = similarity;
        this.duplicateStatut = statut;
    }

    public void clearDuplicate() {
        setDuplicate(null, null, null);
    }

    public void setVision(Map<String, Object> result, LocalDateTime at) {
        this.aiVisionResult = result;
        this.aiVisionUpdatedAt = at;
    }

    public String getPriceHint() {
        return priceHint;
    }

    public void setPriceHint(String priceHint) {
        this.priceHint = priceHint;
    }

    public LocalDateTime getPriceHintAnsweredAt() {
        return priceHintAnsweredAt;
    }

    public void setPriceHintAnsweredAt(LocalDateTime at) {
        this.priceHintAnsweredAt = at;
    }

    public void setToCheck(boolean toCheck) {
        this.toCheck = toCheck;
    }

    public Long getAnnonceId() {
        return annonceId;
    }

    public Integer getAiScore() {
        return aiScore;
    }

    public Integer getFraudScore() {
        return fraudScore;
    }

    public String getFraudStatut() {
        return fraudStatut;
    }

    public List<String> getFraudAlertes() {
        return fraudAlertes;
    }

    public Long getDuplicateOfId() {
        return duplicateOfId;
    }

    public Double getDuplicateSimilarity() {
        return duplicateSimilarity;
    }

    public String getDuplicateStatut() {
        return duplicateStatut;
    }

    public Map<String, Object> getAiVisionResult() {
        return aiVisionResult;
    }

    public LocalDateTime getAiVisionUpdatedAt() {
        return aiVisionUpdatedAt;
    }
}
