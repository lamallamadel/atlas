package com.example.backend.repository;

import com.example.backend.entity.OrganizationEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrganizationRepository extends JpaRepository<OrganizationEntity, Long> {

    Optional<OrganizationEntity> findByOrgId(String orgId);

    /** Même lecture, ligne verrouillée jusqu'à la fin de la transaction (création unique par agence). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OrganizationEntity o where o.orgId = :orgId")
    Optional<OrganizationEntity> lockByOrgId(@Param("orgId") String orgId);

    Optional<OrganizationEntity> findByPublicKey(String publicKey);

    java.util.List<OrganizationEntity> findByOrgIdIn(java.util.Collection<String> orgIds);

    java.util.List<OrganizationEntity> findByVerificationStatus(String verificationStatus);

    /** Agences dont l'adresse de contact est celle-ci (parrainage, SF-14). */
    java.util.List<OrganizationEntity> findByContactEmailIgnoreCase(String contactEmail);

    boolean existsByOwnerPhone(String ownerPhone);

    long countByOrgTypeAndVerifiedTrue(String orgType);
}
