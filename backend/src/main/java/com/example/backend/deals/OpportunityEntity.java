package com.example.backend.deals;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DealScope;
import com.example.backend.security.DossierScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** Affaire que l'agence essaie de conclure ; son statut est celui du dossier (ADR 0015). */
@Entity
@Table(name = "opportunity")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DealScope.OPPORTUNITY,
        deduceAliasInjectionPoints = false)
@EntityListeners(AuditingEntityListener.class)
public class OpportunityEntity extends BaseEntity {

    public enum Kind {
        PURCHASE,
        RENTAL,
        MANDATE,
        B2B
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "kind", nullable = false, length = 16)
    private Kind kind;

    public Long getId() {
        return id;
    }

    public Kind getKind() {
        return kind;
    }

    public void setKind(Kind kind) {
        this.kind = kind;
    }
}
