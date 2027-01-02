package com.example.backend.repository;

import com.example.backend.entity.OrganizationEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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

    /** Agence créée depuis une démo gagnée (SF-04, EX-DEM-026). */
    Optional<OrganizationEntity> findByDemoDossierId(Long demoDossierId);

    java.util.List<OrganizationEntity> findByOrgIdIn(java.util.Collection<String> orgIds);

    /** Toutes les organisations d'un type (table des volumes de la console, SF-33). */
    java.util.List<OrganizationEntity> findByOrgType(String orgType);

    java.util.List<OrganizationEntity> findByVerificationStatus(String verificationStatus);

    /** Agences dont l'adresse de contact est celle-ci (parrainage, SF-14). */
    java.util.List<OrganizationEntity> findByContactEmailIgnoreCase(String contactEmail);

    boolean existsByOwnerPhone(String ownerPhone);

    /** Organisation personnelle du propriétaire inscrit avec ce numéro (E.164). */
    Optional<OrganizationEntity> findFirstByOwnerPhone(String ownerPhone);

    long countByOrgTypeAndVerifiedTrue(String orgType);

    boolean existsByOrgIdAndSuspendedAtIsNotNull(String orgId);

    @Query(
            "select count(o) from OrganizationEntity o where o.orgType = :type"
                    + " and o.suspendedAt is null and o.createdAt < :before")
    long countActiveCreatedBefore(
            @Param("type") String type, @Param("before") java.time.LocalDateTime before);

    /** Parmi elles, celles dont la ville ou le téléphone manque (étape AGENCY_INFO). */
    @Query(
            "select count(o) from OrganizationEntity o where o.orgType = :type"
                    + " and o.suspendedAt is null and o.createdAt < :before"
                    + " and (o.city is null or trim(o.city) = ''"
                    + " or o.contactPhone is null or trim(o.contactPhone) = '')")
    long countWithoutContactCreatedBefore(
            @Param("type") String type, @Param("before") java.time.LocalDateTime before);

    @Query("select o.orgId from OrganizationEntity o where o.suspendedAt is not null")
    java.util.Set<String> findSuspendedOrgIds();

    /** Liste de l'équipe Atlas ; {@code pattern} en minuscules, caractère d'échappement « ! ». */
    @Query(
            "select o from OrganizationEntity o where (:pattern is null"
                    + " or lower(o.displayName) like :pattern escape '!'"
                    + " or lower(o.orgId) like :pattern escape '!')"
                    + " and (:type is null or o.orgType = :type)"
                    + " and (:suspended is null"
                    + " or (:suspended = true and o.suspendedAt is not null)"
                    + " or (:suspended = false and o.suspendedAt is null))"
                    + " order by lower(o.displayName), o.orgId")
    Page<OrganizationEntity> searchForPlatform(
            @Param("pattern") String pattern,
            @Param("type") String type,
            @Param("suspended") Boolean suspended,
            Pageable page);
}
