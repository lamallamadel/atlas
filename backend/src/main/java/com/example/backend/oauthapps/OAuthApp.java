package com.example.backend.oauthapps;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Application privée d'une agence (SF-28, EX-OAU-001), miroir d'un client Keycloak. Sans filtre
 * d'agence : l'API publique la retrouve par son {@code client_id} ; {@link OAuthAppService} compare
 * l'agence lui-même.
 */
@Entity
@Table(name = "oauth_app")
public class OAuthApp extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "client_id", nullable = false, length = 100, unique = true)
    private String clientId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    /** Adresses de retour exactes, une par ligne. */
    @Column(name = "redirect_uris", nullable = false, length = 4000)
    private String redirectUris;

    @Column(nullable = false, length = 255)
    private String scopes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OAuthAppStatus status = OAuthAppStatus.ACTIVE;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private OAuthAppKind kind = OAuthAppKind.SERVER;

    /** Assistant d'une connexion MCP ; vide pour une application privée. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private McpAssistant assistant;

    @Column(name = "secret_rotated_at")
    private LocalDateTime secretRotatedAt;

    /** Fin de validité de l'ancien secret chez Keycloak (EX-OAU-003) ; le secret n'est pas ici. */
    @Column(name = "previous_secret_until")
    private LocalDateTime previousSecretUntil;

    public Long getId() {
        return id;
    }

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public List<String> redirectUriList() {
        return redirectUris == null || redirectUris.isBlank()
                ? List.of()
                : Arrays.stream(redirectUris.split("\n")).filter(s -> !s.isBlank()).toList();
    }

    public void setRedirectUriList(List<String> uris) {
        this.redirectUris = String.join("\n", uris);
    }

    public Set<OAuthScope> scopeSet() {
        return OAuthScope.parse(scopes);
    }

    public void setScopeSet(Set<OAuthScope> scopes) {
        this.scopes = OAuthScope.join(scopes);
    }

    public OAuthAppStatus getStatus() {
        return status;
    }

    public void setStatus(OAuthAppStatus status) {
        this.status = status;
    }

    public OAuthAppKind getKind() {
        return kind;
    }

    public McpAssistant getAssistant() {
        return assistant;
    }

    public void setAssistant(McpAssistant assistant) {
        this.kind = OAuthAppKind.MCP;
        this.assistant = assistant;
    }

    public LocalDateTime getSecretRotatedAt() {
        return secretRotatedAt;
    }

    public void setSecretRotatedAt(LocalDateTime secretRotatedAt) {
        this.secretRotatedAt = secretRotatedAt;
    }

    public LocalDateTime getPreviousSecretUntil() {
        return previousSecretUntil;
    }

    public void setPreviousSecretUntil(LocalDateTime previousSecretUntil) {
        this.previousSecretUntil = previousSecretUntil;
    }
}
