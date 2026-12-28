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
import org.hibernate.annotations.Filter;

/** Choix d'une agence pour ses membres (EX-OAU-009) ; sans ligne : {@code ALLOWED_ONLY}. */
@Entity
@Table(name = "oauth_org_policy")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class OAuthOrgPolicy extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "member_policy", nullable = false, length = 20)
    private OAuthMemberPolicy memberPolicy = OAuthMemberPolicy.ALLOWED_ONLY;

    public Long getId() {
        return id;
    }

    public OAuthMemberPolicy getMemberPolicy() {
        return memberPolicy;
    }

    public void setMemberPolicy(OAuthMemberPolicy memberPolicy) {
        this.memberPolicy = memberPolicy;
    }
}
