package com.example.backend.listingalert;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/**
 * Dernier contrôle de diffusion d'une annonce (SF-33, lot 3) : une ligne par annonce, récrite à
 * chaque contrôle. Sert au chiffre « Annonces contrôlées » de la carte de l'agent.
 */
@Entity
@Table(name = "listing_check")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class ListingCheck {

    @Id
    @Column(name = "annonce_id")
    private Long annonceId;

    @Column(name = "org_id", nullable = false)
    private String orgId;

    @Column(name = "checked_at", nullable = false)
    private LocalDateTime checkedAt;

    protected ListingCheck() {}

    ListingCheck(Long annonceId, String orgId, LocalDateTime checkedAt) {
        this.annonceId = annonceId;
        this.orgId = orgId;
        this.checkedAt = checkedAt;
    }

    void at(LocalDateTime when) {
        checkedAt = when;
    }

    public Long getAnnonceId() {
        return annonceId;
    }

    public String getOrgId() {
        return orgId;
    }

    public LocalDateTime getCheckedAt() {
        return checkedAt;
    }
}
