package com.example.backend.deals;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DealScope;
import com.example.backend.security.DossierScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Filter;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Personne principale d'une affaire (première ligne) et propriétaires de son bien. Le rôle d'un
 * contact et son historique ne sont écrits que dans {@code partie_prenante}.
 */
@Entity
@Table(name = "contact_opportunity")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DealScope.OPPORTUNITY_CHILD,
        deduceAliasInjectionPoints = false)
@EntityListeners(AuditingEntityListener.class)
public class ContactOpportunityEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "contact_id", nullable = false)
    private Long contactId;

    @Column(name = "opportunity_id", nullable = false)
    private Long opportunityId;

    /** Ligne du bien où sa quote-part est écrite ; propriétaires seulement. */
    @Column(name = "property_owner_id")
    private Long propertyOwnerId;

    public Long getPropertyOwnerId() {
        return propertyOwnerId;
    }

    public void setPropertyOwnerId(Long propertyOwnerId) {
        this.propertyOwnerId = propertyOwnerId;
    }

    public Long getId() {
        return id;
    }

    public Long getContactId() {
        return contactId;
    }

    public void setContactId(Long contactId) {
        this.contactId = contactId;
    }

    public Long getOpportunityId() {
        return opportunityId;
    }

    public void setOpportunityId(Long opportunityId) {
        this.opportunityId = opportunityId;
    }
}
