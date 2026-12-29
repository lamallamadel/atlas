package com.example.backend.integrations.connections;

import com.example.backend.entity.BaseEntity;
import com.example.backend.util.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/**
 * Application reliée par un membre (portée {@code USER}) ou par l'agence ({@code ORG}) : SF-15 § 6.
 *
 * <p>Les jetons sont chiffrés au repos et ne sortent jamais de cette entité vers une réponse, un
 * journal ou un export (EX-INT-005). Le statut ne change que par {@link #moveTo}, qui date le
 * changement ; une connexion {@link ConnectionStatus#DECONNECTEE} n'a plus de jeton.
 */
@Entity
@Table(name = "integration_connection")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class IntegrationConnection extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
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

    @Column(name = "account_id", nullable = false, length = 320)
    private String accountId;

    @Column(name = "account_label", length = 320)
    private String accountLabel;

    @Column(name = "granted_scopes", columnDefinition = "TEXT")
    private String grantedScopes;

    @Column(name = "access_token_encrypted", columnDefinition = "TEXT")
    @Convert(converter = EncryptedStringConverter.class)
    private String accessToken;

    @Column(name = "refresh_token_encrypted", columnDefinition = "TEXT")
    @Convert(converter = EncryptedStringConverter.class)
    private String refreshToken;

    @Column(name = "token_expires_at")
    private LocalDateTime tokenExpiresAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ConnectionStatus status;

    @Column(name = "status_since", nullable = false)
    private LocalDateTime statusSince;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_before_suspension", length = 20)
    private ConnectionStatus statusBeforeSuspension;

    @Column(name = "last_sync_at")
    private LocalDateTime lastSyncAt;

    @Column(name = "sync_cursor", columnDefinition = "TEXT")
    private String syncCursor;

    @Column(name = "failure_count", nullable = false)
    private int failureCount;

    @Column(name = "failing_since")
    private LocalDateTime failingSince;

    @Column(name = "next_attempt_at")
    private LocalDateTime nextAttemptAt;

    @Column(name = "last_error_code", length = 64)
    private String lastErrorCode;

    @Column(name = "reconnect_notified_at")
    private LocalDateTime reconnectNotifiedAt;

    /**
     * Membre qui a relié le compte (V258). Pour une connexion d'agence, ses administrateurs sont
     * prévenus une fois quand ce membre quitte l'agence (R-INT-02).
     */
    @Column(name = "linked_by")
    private String linkedBy;

    /** Avis « relié par un membre parti » envoyé : une seule fois, jusqu'à une nouvelle liaison. */
    @Column(name = "owner_left_notified_at")
    private LocalDateTime ownerLeftNotifiedAt;

    /**
     * Où l'application écrit pour ce compte (V261) : l'agenda choisi par le membre (SF-16,
     * EX-AGD-010). Nul : l'emplacement par défaut (l'agenda principal).
     */
    @Column(name = "target_id", length = 1024)
    private String targetId;

    @Column(name = "target_label", length = 255)
    private String targetLabel;

    protected IntegrationConnection() {}

    /** Connexion d'un membre. */
    public static IntegrationConnection forUser(
            String orgId,
            String userId,
            IntegrationProvider provider,
            IntegrationProduct product,
            String accountId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("Une connexion personnelle a un membre");
        }
        return create(orgId, userId, ScopeLevel.USER, provider, product, accountId);
    }

    /**
     * Une connexion déconnectée, sans jeton, change de propriétaire : un autre membre (ou l'agence)
     * relie le même compte après un départ ou une déconnexion.
     */
    public void handOverTo(ScopeLevel scope, String newUserId) {
        if (hasTokens() || status != ConnectionStatus.DECONNECTEE) {
            throw new IllegalStateException("Seule une connexion déconnectée change de main");
        }
        if (scope == ScopeLevel.USER && (newUserId == null || newUserId.isBlank())) {
            throw new IllegalArgumentException("Une connexion personnelle a un membre");
        }
        this.scopeLevel = scope;
        this.userId = scope == ScopeLevel.USER ? newUserId : null;
    }

    /** Connexion de l'agence, sans membre propriétaire (R-INT-02). */
    public static IntegrationConnection forOrg(
            String orgId,
            IntegrationProvider provider,
            IntegrationProduct product,
            String accountId) {
        return create(orgId, null, ScopeLevel.ORG, provider, product, accountId);
    }

    private static IntegrationConnection create(
            String orgId,
            String userId,
            ScopeLevel scope,
            IntegrationProvider provider,
            IntegrationProduct product,
            String accountId) {
        if (accountId == null || accountId.isBlank()) {
            throw new IllegalArgumentException("Le compte relié est identifié");
        }
        IntegrationConnection c = new IntegrationConnection();
        c.setOrgId(orgId);
        c.userId = userId;
        c.scopeLevel = scope;
        c.provider = provider;
        c.product = product;
        c.accountId = accountId;
        c.status = ConnectionStatus.DECONNECTEE;
        c.statusSince = LocalDateTime.now();
        return c;
    }

    /**
     * Change d'état et le date ; rien si l'état est déjà celui-là. Passer à {@code DECONNECTEE}
     * efface les jetons ; revenir à {@code CONNECTEE} ou {@code INCOMPLETE} remet à zéro les
     * erreurs passagères et la notification « à reconnecter » (un prochain épisode en enverra une).
     */
    public void moveTo(ConnectionStatus next, LocalDateTime now) {
        if (next == status) {
            return;
        }
        if (next == ConnectionStatus.SUSPENDUE) {
            statusBeforeSuspension = status;
        } else if (status == ConnectionStatus.SUSPENDUE) {
            statusBeforeSuspension = null;
        }
        status = next;
        statusSince = now;
        if (next == ConnectionStatus.DECONNECTEE) {
            clearTokens();
        }
        if (next == ConnectionStatus.CONNECTEE || next == ConnectionStatus.INCOMPLETE) {
            reconnectNotifiedAt = null;
            clearFailures();
        }
    }

    /** Appel réussi : plus d'erreur passagère en cours. */
    public void clearFailures() {
        failureCount = 0;
        failingSince = null;
        nextAttemptAt = null;
        lastErrorCode = null;
    }

    /** Fin d'une suspension par l'équipe Atlas : l'état d'avant revient. */
    public void resume(LocalDateTime now) {
        if (status != ConnectionStatus.SUSPENDUE) {
            return;
        }
        ConnectionStatus previous =
                statusBeforeSuspension != null
                        ? statusBeforeSuspension
                        : ConnectionStatus.A_RECONNECTER;
        moveTo(previous, now);
    }

    /** Nouveaux jetons rendus par l'éditeur (connexion ou renouvellement). */
    public void storeTokens(String access, String refresh, LocalDateTime expiresAt) {
        this.accessToken = access;
        if (refresh != null) {
            // Certains éditeurs ne renvoient pas de nouveau jeton de renouvellement : on garde
            // l'ancien.
            this.refreshToken = refresh;
        }
        this.tokenExpiresAt = expiresAt;
    }

    public void clearTokens() {
        accessToken = null;
        refreshToken = null;
        tokenExpiresAt = null;
    }

    /** Erreur passagère de l'éditeur : un échec de plus, prochain essai à {@code retryAt}. */
    public void recordTransientFailure(String errorCode, LocalDateTime now, LocalDateTime retryAt) {
        if (failingSince == null) {
            failingSince = now;
        }
        failureCount++;
        lastErrorCode = errorCode;
        nextAttemptAt = retryAt;
    }

    /** Un membre (re)relie le compte : il en devient l'auteur, l'avis de départ repart à zéro. */
    public void markLinkedBy(String userId) {
        this.linkedBy = userId;
        this.ownerLeftNotifiedAt = null;
    }

    public String getLinkedBy() {
        return linkedBy;
    }

    public LocalDateTime getOwnerLeftNotifiedAt() {
        return ownerLeftNotifiedAt;
    }

    public String getTargetId() {
        return targetId;
    }

    public String getTargetLabel() {
        return targetLabel;
    }

    /** Emplacement choisi par le membre ; {@code null} revient à l'emplacement par défaut. */
    public void setTarget(String id, String label) {
        this.targetId = id;
        this.targetLabel = id == null ? null : label;
    }

    public void markOwnerLeftNotified(LocalDateTime now) {
        this.ownerLeftNotifiedAt = now;
    }

    public boolean hasTokens() {
        return accessToken != null || refreshToken != null;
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

    public String getAccountId() {
        return accountId;
    }

    public String getAccountLabel() {
        return accountLabel;
    }

    public void setAccountLabel(String accountLabel) {
        this.accountLabel = accountLabel;
    }

    public String getGrantedScopes() {
        return grantedScopes;
    }

    public void setGrantedScopes(String grantedScopes) {
        this.grantedScopes = grantedScopes;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public LocalDateTime getTokenExpiresAt() {
        return tokenExpiresAt;
    }

    public ConnectionStatus getStatus() {
        return status;
    }

    public LocalDateTime getStatusSince() {
        return statusSince;
    }

    public ConnectionStatus getStatusBeforeSuspension() {
        return statusBeforeSuspension;
    }

    public LocalDateTime getLastSyncAt() {
        return lastSyncAt;
    }

    public void setLastSyncAt(LocalDateTime lastSyncAt) {
        this.lastSyncAt = lastSyncAt;
    }

    public String getSyncCursor() {
        return syncCursor;
    }

    public void setSyncCursor(String syncCursor) {
        this.syncCursor = syncCursor;
    }

    public int getFailureCount() {
        return failureCount;
    }

    public LocalDateTime getFailingSince() {
        return failingSince;
    }

    public LocalDateTime getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getLastErrorCode() {
        return lastErrorCode;
    }

    public LocalDateTime getReconnectNotifiedAt() {
        return reconnectNotifiedAt;
    }

    public void markReconnectNotified(LocalDateTime now) {
        this.reconnectNotifiedAt = now;
    }
}
