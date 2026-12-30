package com.example.backend.entity;

import com.example.backend.entity.enums.TemplateCategory;
import com.example.backend.entity.enums.TemplateSource;
import com.example.backend.entity.enums.TemplateStatus;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Modèle de message WhatsApp d'une agence, dans une langue. {@code components} et {@code variables}
 * sont ceux que Meta a reçus ; {@code draft} garde le texte retouché d'un modèle approuvé jusqu'à
 * son envoi : l'ancien reste en service en attendant.
 */
@Entity
@Table(
        name = "whatsapp_template",
        uniqueConstraints = @UniqueConstraint(columnNames = {"org_id", "name", "language"}))
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@EntityListeners(AuditingEntityListener.class)
public class WhatsAppTemplate extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", updatable = false, nullable = false)
    private Long id;

    /** Nom technique chez Meta, calculé par Atlas. */
    @Column(name = "name", nullable = false, length = 512)
    private String name;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20)
    private TemplateSource source = TemplateSource.AGENCY;

    @Column(name = "language", nullable = false, length = 10)
    private String language;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 50)
    private TemplateCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    private TemplateStatus status;

    /** Identifiant chez Meta ; null tant que rien n'est parti. */
    @Column(name = "whatsapp_template_id", length = 255)
    private String whatsAppTemplateId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "components", columnDefinition = "jsonb")
    private List<Map<String, Object>> components;

    /** Codes {@code TemplateField}, dans l'ordre de {{1}}, {{2}}… */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "variables", columnDefinition = "jsonb")
    private List<String> variables;

    /** {@code {"text": …}} : texte retouché, pas encore envoyé à Meta. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "draft", columnDefinition = "jsonb")
    private Map<String, Object> draft;

    /** Code du refus donné par Meta. */
    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    /** Dernière réponse de Meta sur ce modèle. */
    @Column(name = "checked_at")
    private LocalDateTime checkedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public TemplateSource getSource() {
        return source;
    }

    public void setSource(TemplateSource source) {
        this.source = source;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public TemplateCategory getCategory() {
        return category;
    }

    public void setCategory(TemplateCategory category) {
        this.category = category;
    }

    public TemplateStatus getStatus() {
        return status;
    }

    public void setStatus(TemplateStatus status) {
        this.status = status;
    }

    public String getWhatsAppTemplateId() {
        return whatsAppTemplateId;
    }

    public void setWhatsAppTemplateId(String whatsAppTemplateId) {
        this.whatsAppTemplateId = whatsAppTemplateId;
    }

    public List<Map<String, Object>> getComponents() {
        return components;
    }

    public void setComponents(List<Map<String, Object>> components) {
        this.components = components;
    }

    public List<String> getVariables() {
        return variables;
    }

    public void setVariables(List<String> variables) {
        this.variables = variables;
    }

    public Map<String, Object> getDraft() {
        return draft;
    }

    public void setDraft(Map<String, Object> draft) {
        this.draft = draft;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public void setRejectionReason(String rejectionReason) {
        this.rejectionReason = rejectionReason;
    }

    public LocalDateTime getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(LocalDateTime submittedAt) {
        this.submittedAt = submittedAt;
    }

    public LocalDateTime getCheckedAt() {
        return checkedAt;
    }

    public void setCheckedAt(LocalDateTime checkedAt) {
        this.checkedAt = checkedAt;
    }
}
