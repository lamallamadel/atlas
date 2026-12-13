package com.example.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Document d'un mandat, généré depuis le modèle et figé (spec 13, UC-P7). Inter-organisations : lu
 * par le propriétaire et par l'agence du mandat, à travers {@code MandateDocumentService}.
 */
@Entity
@Table(name = "mandate_document")
public class MandateDocumentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "mandate_id", nullable = false, updatable = false, unique = true)
    private Long mandateId;

    @Column(name = "template_version", nullable = false, updatable = false, length = 40)
    private String templateVersion;

    @Column(name = "template_validated", nullable = false, updatable = false)
    private boolean templateValidated;

    @Column(name = "content_html", nullable = false, updatable = false, columnDefinition = "TEXT")
    private String contentHtml;

    @Column(name = "content_sha256", nullable = false, updatable = false, length = 64)
    private String contentSha256;

    @Column(name = "signed_html", columnDefinition = "TEXT")
    private String signedHtml;

    @Column(name = "signed_sha256", length = 64)
    private String signedSha256;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    public Long getId() {
        return id;
    }

    public Long getMandateId() {
        return mandateId;
    }

    public void setMandateId(Long mandateId) {
        this.mandateId = mandateId;
    }

    public String getTemplateVersion() {
        return templateVersion;
    }

    public void setTemplateVersion(String templateVersion) {
        this.templateVersion = templateVersion;
    }

    public boolean isTemplateValidated() {
        return templateValidated;
    }

    public void setTemplateValidated(boolean templateValidated) {
        this.templateValidated = templateValidated;
    }

    public String getContentHtml() {
        return contentHtml;
    }

    public void setContentHtml(String contentHtml) {
        this.contentHtml = contentHtml;
    }

    public String getContentSha256() {
        return contentSha256;
    }

    public void setContentSha256(String contentSha256) {
        this.contentSha256 = contentSha256;
    }

    public String getSignedHtml() {
        return signedHtml;
    }

    public void setSignedHtml(String signedHtml) {
        this.signedHtml = signedHtml;
    }

    public String getSignedSha256() {
        return signedSha256;
    }

    public void setSignedSha256(String signedSha256) {
        this.signedSha256 = signedSha256;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(LocalDateTime completedAt) {
        this.completedAt = completedAt;
    }
}
