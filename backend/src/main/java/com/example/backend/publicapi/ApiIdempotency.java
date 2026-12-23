package com.example.backend.publicapi;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * Réponse déjà donnée à une création de lead portant une clé d'idempotence (SF-20, EX-API-008) :
 * rejouée telle quelle pendant 24 heures si le même contenu revient, refusée (409) s'il diffère.
 */
@Entity
@Table(name = "api_idempotency")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class ApiIdempotency extends BaseEntity {

    public static final java.time.Duration VALIDITY = java.time.Duration.ofHours(24);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "api_key_id", updatable = false)
    private Long apiKeyId;

    @Column(name = "idempotency_key", nullable = false, length = 255, updatable = false)
    private String idempotencyKey;

    /** SHA-256 du contenu envoyé : la même clé avec un autre contenu est refusée. */
    @Column(name = "request_hash", nullable = false, length = 64, updatable = false)
    private String requestHash;

    @Column(name = "response_status", nullable = false)
    private int responseStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_body", columnDefinition = "jsonb")
    private Map<String, Object> responseBody;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    protected ApiIdempotency() {}

    public ApiIdempotency(
            String orgId,
            Long apiKeyId,
            String idempotencyKey,
            String requestHash,
            LocalDateTime now) {
        this(orgId, apiKeyId, idempotencyKey, requestHash, now, VALIDITY);
    }

    public ApiIdempotency(
            String orgId,
            Long apiKeyId,
            String idempotencyKey,
            String requestHash,
            LocalDateTime now,
            java.time.Duration validity) {
        setOrgId(orgId);
        this.apiKeyId = apiKeyId;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.expiresAt = now.plus(validity);
    }

    public boolean expired(LocalDateTime now) {
        return !expiresAt.isAfter(now);
    }

    public void answer(int status, Map<String, Object> body) {
        this.responseStatus = status;
        this.responseBody = body;
    }

    public Long getId() {
        return id;
    }

    public Long getApiKeyId() {
        return apiKeyId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public int getResponseStatus() {
        return responseStatus;
    }

    public Map<String, Object> getResponseBody() {
        return responseBody;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }
}
