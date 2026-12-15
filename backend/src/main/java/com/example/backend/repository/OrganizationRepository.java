package com.example.backend.repository;

import com.example.backend.entity.OrganizationEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationRepository extends JpaRepository<OrganizationEntity, Long> {

    Optional<OrganizationEntity> findByOrgId(String orgId);

    Optional<OrganizationEntity> findByPublicKey(String publicKey);

    java.util.List<OrganizationEntity> findByOrgIdIn(java.util.Collection<String> orgIds);

    java.util.List<OrganizationEntity> findByVerificationStatus(String verificationStatus);

    /** Agences dont l'adresse de contact est celle-ci (parrainage, SF-14). */
    java.util.List<OrganizationEntity> findByContactEmailIgnoreCase(String contactEmail);

    boolean existsByOwnerPhone(String ownerPhone);

    long countByOrgTypeAndVerifiedTrue(String orgType);
}
