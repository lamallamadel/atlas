package com.example.backend.people;

import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ContactRepository extends JpaRepository<ContactEntity, Long> {

    /** Un contact confidentiel ne se trouve que par ceux qui ont le droit de le voir. */
    String SEEN = " AND (:all = TRUE OR c.confidential = FALSE OR c.createdBy = :userId)";

    /** Contacts qui portent ce téléphone ou cet e-mail ; proposés, jamais fusionnés. */
    @Query(
            "SELECT c FROM ContactEntity c WHERE c.orgId = :orgId AND c.archivedAt IS NULL AND"
                    + " (c.phone IN :phones OR LOWER(c.email) = LOWER(TRIM(:email))) ORDER BY c.id")
    List<ContactEntity> findMatching(
            @Param("orgId") String orgId,
            @Param("phones") Collection<String> phones,
            @Param("email") String email);

    @Query(
            "SELECT c FROM ContactEntity c WHERE c.orgId = :orgId AND c.archivedAt IS NULL"
                    + SEEN
                    + " AND (LOWER(c.displayName) LIKE :q ESCAPE '\\' OR LOWER(c.email) LIKE :q"
                    + " ESCAPE '\\' OR c.phone LIKE :q ESCAPE '\\')")
    Page<ContactEntity> search(
            @Param("orgId") String orgId,
            @Param("q") String pattern,
            @Param("userId") String userId,
            @Param("all") boolean all,
            Pageable pageable);

    @Query("SELECT c FROM ContactEntity c WHERE c.orgId = :orgId AND c.archivedAt IS NULL" + SEEN)
    Page<ContactEntity> findActive(
            @Param("orgId") String orgId,
            @Param("userId") String userId,
            @Param("all") boolean all,
            Pageable pageable);

    /** Contacts archivés (SF-03, D8) : hors de la liste et des propositions, jamais effacés. */
    @Query(
            "SELECT c FROM ContactEntity c WHERE c.orgId = :orgId AND c.archivedAt IS NOT NULL"
                    + SEEN)
    Page<ContactEntity> findArchived(
            @Param("orgId") String orgId,
            @Param("userId") String userId,
            @Param("all") boolean all,
            Pageable pageable);

    @Query(
            "SELECT c FROM ContactEntity c WHERE c.orgId = :orgId AND c.archivedAt IS NOT NULL"
                    + SEEN
                    + " AND (LOWER(c.displayName) LIKE :q ESCAPE '\\' OR LOWER(c.email) LIKE :q"
                    + " ESCAPE '\\' OR c.phone LIKE :q ESCAPE '\\')")
    Page<ContactEntity> searchArchived(
            @Param("orgId") String orgId,
            @Param("q") String pattern,
            @Param("userId") String userId,
            @Param("all") boolean all,
            Pageable pageable);

    java.util.List<ContactEntity> findByOrgIdAndSocieteIdAndArchivedAtIsNullOrderByDisplayName(
            String orgId, Long societeId);

    /** Contacts inscrits dans une campagne ; un contact confidentiel ne s'y inscrit pas. */
    @Query(
            "SELECT c FROM ContactEntity c WHERE c.orgId = :orgId AND c.archivedAt IS NULL AND"
                    + " c.confidential = FALSE AND c.id IN (SELECT m.contactId FROM"
                    + " CampaignContactEntity m WHERE m.campaignId = :campaignId)")
    Page<ContactEntity> findOfCampaign(
            @Param("orgId") String orgId, @Param("campaignId") Long campaignId, Pageable pageable);

    /** Contacts qu'on peut inscrire dans une campagne : ni confidentiels, ni déjà inscrits. */
    @Query(
            "SELECT c FROM ContactEntity c WHERE c.orgId = :orgId AND c.archivedAt IS NULL AND"
                    + " c.confidential = FALSE AND (LOWER(c.displayName) LIKE :q ESCAPE '\\' OR"
                    + " LOWER(c.email) LIKE :q ESCAPE '\\' OR c.phone LIKE :q ESCAPE '\\') AND c.id"
                    + " NOT IN (SELECT m.contactId FROM CampaignContactEntity m WHERE m.campaignId ="
                    + " :campaignId)")
    Page<ContactEntity> findCampaignCandidates(
            @Param("orgId") String orgId,
            @Param("q") String pattern,
            @Param("campaignId") Long campaignId,
            Pageable pageable);
}
