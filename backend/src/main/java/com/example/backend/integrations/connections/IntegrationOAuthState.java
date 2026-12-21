package com.example.backend.integrations.connections;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/**
 * Connexion en cours : empreinte (SHA-256) du paramètre « state » envoyé à l'éditeur, liée au
 * membre qui l'a demandée et valable 10 minutes (EX-INT-004). Remplacera {@code
 * calendar_oauth_state}.
 */
@Entity
@Table(name = "integration_oauth_state")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class IntegrationOAuthState extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 20)
    private IntegrationProvider provider;

    @Enumerated(EnumType.STRING)
    @Column(name = "product", nullable = false, length = 20)
    private IntegrationProduct product;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope_level", nullable = false, length = 10)
    private ScopeLevel scopeLevel;

    @Column(name = "state_hash", nullable = false, length = 64)
    private String stateHash;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /** Empreinte du secret posé dans le navigateur qui a demandé la connexion. */
    @Column(name = "browser_hash", length = 64)
    private String browserHash;

    protected IntegrationOAuthState() {}

    public IntegrationOAuthState(
            String orgId,
            String userId,
            IntegrationProvider provider,
            IntegrationProduct product,
            ScopeLevel scopeLevel,
            String stateHash,
            String browserHash,
            LocalDateTime expiresAt) {
        setOrgId(orgId);
        this.userId = userId;
        this.provider = provider;
        this.product = product;
        this.scopeLevel = scopeLevel;
        this.stateHash = stateHash;
        this.browserHash = browserHash;
        this.expiresAt = expiresAt;
    }

    /** Le retour arrive dans le navigateur qui a demandé la connexion (empreintes égales). */
    public boolean sameBrowser(String hash) {
        return browserHash != null
                && hash != null
                && MessageDigest.isEqual(
                        browserHash.getBytes(StandardCharsets.US_ASCII),
                        hash.getBytes(StandardCharsets.US_ASCII));
    }

    /** L'état n'a pas expiré et a été émis pour ce membre. */
    public boolean validFor(String userId, LocalDateTime now) {
        return this.userId.equals(userId) && now.isBefore(expiresAt);
    }

    public Long getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public IntegrationProvider getProvider() {
        return provider;
    }

    public IntegrationProduct getProduct() {
        return product;
    }

    public ScopeLevel getScopeLevel() {
        return scopeLevel;
    }

    public String getStateHash() {
        return stateHash;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }
}
