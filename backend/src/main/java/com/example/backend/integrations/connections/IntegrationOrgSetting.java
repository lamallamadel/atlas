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
import org.hibernate.annotations.Filter;

/**
 * Application autorisée ou interdite par l'administrateur (EX-INT-012) ; sans ligne : autorisée.
 */
@Entity
@Table(name = "integration_org_setting")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class IntegrationOrgSetting extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 20)
    private IntegrationProvider provider;

    @Enumerated(EnumType.STRING)
    @Column(name = "product", nullable = false, length = 20)
    private IntegrationProduct product;

    @Column(name = "allowed", nullable = false)
    private boolean allowed;

    protected IntegrationOrgSetting() {}

    public IntegrationOrgSetting(
            String orgId,
            IntegrationProvider provider,
            IntegrationProduct product,
            boolean allowed) {
        setOrgId(orgId);
        this.provider = provider;
        this.product = product;
        this.allowed = allowed;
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

    public boolean isAllowed() {
        return allowed;
    }

    public void setAllowed(boolean allowed) {
        this.allowed = allowed;
    }
}
