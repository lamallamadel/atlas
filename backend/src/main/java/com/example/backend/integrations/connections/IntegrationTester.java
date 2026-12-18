package com.example.backend.integrations.connections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Locale;

/** Testeur d'une application en accès anticipé (R-INT-10), inscrit par l'équipe Atlas. */
@Entity
@Table(name = "integration_tester")
public class IntegrationTester {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 20)
    private IntegrationProvider provider;

    @Enumerated(EnumType.STRING)
    @Column(name = "product", nullable = false, length = 20)
    private IntegrationProduct product;

    @Column(name = "email", nullable = false, length = 320)
    private String email;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "created_by", updatable = false)
    private String createdBy;

    protected IntegrationTester() {}

    public IntegrationTester(
            IntegrationProvider provider, IntegrationProduct product, String email, String by) {
        this.provider = provider;
        this.product = product;
        this.email = normalize(email);
        this.createdBy = by;
    }

    /** Adresses comparées sans casse ni espaces autour. */
    public static String normalize(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public IntegrationProvider getProvider() {
        return provider;
    }

    public IntegrationProduct getProduct() {
        return product;
    }

    public String getEmail() {
        return email;
    }
}
