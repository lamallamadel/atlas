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
 * Ligne du journal des intégrations (EX-INT-014), gardée 12 mois. {@code detail} est un code ou une
 * phrase courte : jamais de jeton, de contenu ni de trace de l'éditeur.
 */
@Entity
@Table(name = "integration_event")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class IntegrationEvent extends BaseEntity {

    private static final int DETAIL_MAX = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connection_id")
    private Long connectionId;

    @Column(name = "user_id")
    private String userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 20)
    private IntegrationProvider provider;

    @Enumerated(EnumType.STRING)
    @Column(name = "product", nullable = false, length = 20)
    private IntegrationProduct product;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 40)
    private IntegrationEventType eventType;

    @Column(name = "detail", length = DETAIL_MAX)
    private String detail;

    protected IntegrationEvent() {}

    /** Événement d'une connexion, au nom de son membre (vide pour une connexion d'agence). */
    public static IntegrationEvent of(
            IntegrationConnection c, IntegrationEventType type, String detail) {
        IntegrationEvent e = new IntegrationEvent();
        e.setOrgId(c.getOrgId());
        e.connectionId = c.getId();
        e.userId = c.getUserId();
        e.provider = c.getProvider();
        e.product = c.getProduct();
        e.eventType = type;
        e.detail =
                detail == null || detail.length() <= DETAIL_MAX
                        ? detail
                        : detail.substring(0, DETAIL_MAX);
        return e;
    }

    public Long getId() {
        return id;
    }

    public Long getConnectionId() {
        return connectionId;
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

    public IntegrationEventType getEventType() {
        return eventType;
    }

    public String getDetail() {
        return detail;
    }
}
