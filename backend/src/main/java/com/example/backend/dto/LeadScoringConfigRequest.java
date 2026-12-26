package com.example.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.Map;

public class LeadScoringConfigRequest {
    /** Absent sur une mise à jour = inchangé ; jamais vide. Obligatoire à la création. */
    @Pattern(regexp = ".*\\S.*", message = "Nommez la configuration.")
    private String configName;

    private Boolean isActive;

    @Min(value = 0, message = "Le seuil de qualification automatique va de 0 à 100.")
    @Max(value = 100, message = "Le seuil de qualification automatique va de 0 à 100.")
    private Integer autoQualificationThreshold;

    private Boolean autoQualificationEnabled;

    private Map<String, @NotNull @Min(0) @Max(100) Integer> sourceWeights;
    private Map<String, @NotNull @Min(0) @Max(100) Integer> engagementWeights;
    private Map<String, @NotNull @Min(0) @Max(100) Integer> propertyMatchWeights;

    @Min(0)
    @Max(100)
    private Integer responseTimeWeight;

    @Min(1)
    private Integer fastResponseMinutes;

    @Min(1)
    private Integer mediumResponseMinutes;

    public String getConfigName() {
        return configName;
    }

    public void setConfigName(String configName) {
        this.configName = configName;
    }

    public Boolean getIsActive() {
        return isActive;
    }

    public void setIsActive(Boolean isActive) {
        this.isActive = isActive;
    }

    public Boolean getAutoQualificationEnabled() {
        return autoQualificationEnabled;
    }

    public void setAutoQualificationEnabled(Boolean autoQualificationEnabled) {
        this.autoQualificationEnabled = autoQualificationEnabled;
    }

    public Integer getAutoQualificationThreshold() {
        return autoQualificationThreshold;
    }

    public void setAutoQualificationThreshold(Integer autoQualificationThreshold) {
        this.autoQualificationThreshold = autoQualificationThreshold;
    }

    public Map<String, Integer> getSourceWeights() {
        return sourceWeights;
    }

    public void setSourceWeights(Map<String, Integer> sourceWeights) {
        this.sourceWeights = sourceWeights;
    }

    public Map<String, Integer> getEngagementWeights() {
        return engagementWeights;
    }

    public void setEngagementWeights(Map<String, Integer> engagementWeights) {
        this.engagementWeights = engagementWeights;
    }

    public Map<String, Integer> getPropertyMatchWeights() {
        return propertyMatchWeights;
    }

    public void setPropertyMatchWeights(Map<String, Integer> propertyMatchWeights) {
        this.propertyMatchWeights = propertyMatchWeights;
    }

    public Integer getResponseTimeWeight() {
        return responseTimeWeight;
    }

    public void setResponseTimeWeight(Integer responseTimeWeight) {
        this.responseTimeWeight = responseTimeWeight;
    }

    public Integer getFastResponseMinutes() {
        return fastResponseMinutes;
    }

    public void setFastResponseMinutes(Integer fastResponseMinutes) {
        this.fastResponseMinutes = fastResponseMinutes;
    }

    public Integer getMediumResponseMinutes() {
        return mediumResponseMinutes;
    }

    public void setMediumResponseMinutes(Integer mediumResponseMinutes) {
        this.mediumResponseMinutes = mediumResponseMinutes;
    }
}
