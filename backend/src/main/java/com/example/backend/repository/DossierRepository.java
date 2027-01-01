package com.example.backend.repository;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface DossierRepository
        extends JpaRepository<Dossier, Long>, JpaSpecificationExecutor<Dossier> {

    /** Dossiers d'un statut, toutes agences, par tranches après {@code after} (tâches de fond). */
    List<Dossier> findByOpportunityIdIn(java.util.Collection<Long> opportunityIds);

    /** Leads : dossiers pas encore qualifiés ni perdus (ADR 0015), les plus récents d'abord. */
    @Query(
            "SELECT d FROM Dossier d WHERE d.orgId = :orgId AND d.leadId IS NOT NULL AND"
                    + " d.opportunityId IS NULL AND d.status <>"
                    + " com.example.backend.entity.enums.DossierStatus.LOST AND"
                    + " (LOWER(COALESCE(d.leadName, '')) LIKE :q ESCAPE '\\' OR"
                    + " COALESCE(d.leadPhone, '') LIKE :q ESCAPE '\\' OR"
                    + " LOWER(COALESCE(d.leadEmail, '')) LIKE :q ESCAPE '\\') ORDER BY d.createdAt"
                    + " DESC, d.id DESC")
    Page<Dossier> findLeads(@Param("orgId") String orgId, @Param("q") String q, Pageable pageable);

    /** Dossiers qui portent une affaire de ces types, dans ces états (ADR 0015). */
    @Query(
            "SELECT d FROM Dossier d, OpportunityEntity o WHERE o.id = d.opportunityId AND d.orgId"
                    + " = :orgId AND o.kind IN :kinds AND d.status IN :statuses AND"
                    + " (LOWER(COALESCE(d.leadName, '')) LIKE :q ESCAPE '\\' OR COALESCE(d.leadPhone,"
                    + " '') LIKE :q ESCAPE '\\') ORDER BY d.createdAt DESC, d.id DESC")
    Page<Dossier> findDeals(
            @Param("orgId") String orgId,
            @Param("kinds")
                    java.util.Collection<com.example.backend.deals.OpportunityEntity.Kind> kinds,
            @Param("statuses") java.util.Collection<DossierStatus> statuses,
            @Param("q") String q,
            Pageable pageable);

    /** Dossiers d'un contact, par son lead, son affaire, son rôle ou son mandat. */
    @Query(
            "SELECT d FROM Dossier d WHERE d.orgId = :orgId AND (d.leadId IN (SELECT l.id FROM"
                    + " LeadEntity l WHERE l.contactId = :contactId) OR d.opportunityId IN (SELECT"
                    + " o.opportunityId FROM ContactOpportunityEntity o WHERE o.contactId ="
                    + " :contactId) OR (d.opportunityId IS NOT NULL AND d.id IN (SELECT"
                    + " p.dossier.id FROM PartiePrenanteEntity p WHERE p.contactId = :contactId))"
                    + " OR d.contactId = :contactId) ORDER BY d.createdAt DESC")
    List<Dossier> findByContact(@Param("orgId") String orgId, @Param("contactId") Long contactId);

    /**
     * Dossiers sans lead ou sans affaire alors que leur type et leur statut l'exigent (ADR 0015).
     */
    @Query(
            "SELECT d.id FROM Dossier d WHERE (d.leadId IS NULL AND (d.caseType IS NULL OR"
                    + " d.caseType NOT IN ('CRM_MANDATE_SALE', 'CRM_MANDATE_RENT'))) OR"
                    + " (d.opportunityId IS NULL AND d.statusCode NOT IN ('CRM_NEW',"
                    + " 'CRM_QUALIFYING', 'CRM_MANDATE_PENDING', 'B2B_NEW', 'CRM_CLOSED_LOST',"
                    + " 'B2B_LOST')) ORDER BY d.id")
    List<Long> findIdsWithoutDeal();

    @Query("SELECT d.id FROM Dossier d WHERE d.status = :status AND d.id > :after ORDER BY d.id")
    List<Long> findIdsByStatusAfter(
            @Param("status") DossierStatus status, @Param("after") Long after, Pageable page);

    /** Nombre de dossiers de l'agence, quel que soit leur statut (liste de démarrage). */
    long countByOrgId(String orgId);

    /**
     * Leads entrants du web (portail, portails tiers, vitrine) depuis une date, hors dossiers nés
     * de la bourse aux mandats : id et date de création.
     */
    @Query(
            "SELECT d.id, d.createdAt FROM Dossier d WHERE d.orgId = :orgId"
                    + " AND d.source = com.example.backend.entity.enums.DossierSource.WEB"
                    + " AND (d.leadSource IS NULL OR d.leadSource <> :excluded)"
                    + " AND d.createdAt >= :since")
    List<Object[]> findWebLeadTimes(
            @Param("orgId") String orgId,
            @Param("excluded") String excludedLeadSource,
            @Param("since") java.time.LocalDateTime since);

    @Query(
            "SELECT DISTINCT d FROM Dossier d JOIN d.parties p WHERE"
                    + " REPLACE(REPLACE(REPLACE(p.phone, ' ', ''), '.', ''), '-', '') IN :phones AND"
                    + " d.status NOT IN :excludedStatuses")
    List<Dossier> findByPartiesPhoneAndStatusNotIn(
            @Param("phones") java.util.Collection<String> phones,
            @Param("excludedStatuses") List<DossierStatus> excludedStatuses);

    /** Parties prenantes de même téléphone, dans une agence (SF-31, EX-QDD-011). */
    @Query(
            "SELECT DISTINCT d FROM Dossier d JOIN d.parties p WHERE"
                    + " REPLACE(REPLACE(REPLACE(p.phone, ' ', ''), '.', ''), '-', '') IN :phones AND"
                    + " d.orgId = :orgId AND d.status NOT IN :excludedStatuses")
    List<Dossier> findByPartiesPhoneAndOrgIdAndStatusNotIn(
            @Param("phones") java.util.Collection<String> phones,
            @Param("orgId") String orgId,
            @Param("excludedStatuses") List<DossierStatus> excludedStatuses);

    /** Parties prenantes de même e-mail, sans majuscules ni espaces (SF-31, EX-QDD-011). */
    @Query(
            "SELECT DISTINCT d FROM Dossier d JOIN d.parties p WHERE LOWER(p.email) ="
                    + " LOWER(TRIM(:email)) AND d.orgId = :orgId AND d.status NOT IN"
                    + " :excludedStatuses")
    List<Dossier> findByPartiesEmailAndOrgIdAndStatusNotIn(
            @Param("email") String email,
            @Param("orgId") String orgId,
            @Param("excludedStatuses") List<DossierStatus> excludedStatuses);

    /** Acheteurs en cours ayant des critères de recherche (matching inverse). */
    List<Dossier> findByOrgIdAndSearchCriteriaIsNotNullAndStatusNotIn(
            String orgId, java.util.Collection<DossierStatus> statuses);

    @Query(
            "SELECT DISTINCT d FROM Dossier d WHERE (d.leadId IN (SELECT l.id FROM LeadEntity l"
                    + " WHERE REPLACE(REPLACE(REPLACE(l.phone, ' ', ''), '.', ''), '-', '') IN :phones)"
                    + " OR d.contactId IN (SELECT c.id FROM ContactEntity c WHERE"
                    + " REPLACE(REPLACE(REPLACE(c.phone, ' ', ''), '.', ''), '-', '') IN :phones AND"
                    + " c.confidential = FALSE)) AND d.status NOT IN :excludedStatuses")
    List<Dossier> findByLeadPhoneAndStatusNotIn(
            @Param("phones") java.util.Collection<String> phones,
            @Param("excludedStatuses") List<DossierStatus> excludedStatuses);

    @Query(
            "SELECT DISTINCT d FROM Dossier d WHERE (d.leadId IN (SELECT l.id FROM LeadEntity l"
                    + " WHERE REPLACE(REPLACE(REPLACE(l.phone, ' ', ''), '.', ''), '-', '') IN :phones)"
                    + " OR d.contactId IN (SELECT c.id FROM ContactEntity c WHERE"
                    + " REPLACE(REPLACE(REPLACE(c.phone, ' ', ''), '.', ''), '-', '') IN :phones AND"
                    + " c.confidential = FALSE)) AND d.orgId = :orgId AND d.status NOT IN"
                    + " :excludedStatuses")
    List<Dossier> findByAnyLeadPhoneAndOrgIdAndStatusNotIn(
            @Param("phones") java.util.Collection<String> phones,
            @Param("orgId") String orgId,
            @Param("excludedStatuses") List<DossierStatus> excludedStatuses);

    /** Le même numéro, qu'il soit écrit 06…, +212… ou 00212…. */
    default List<Dossier> findByLeadPhoneAndOrgIdAndStatusNotIn(
            String phone, String orgId, List<DossierStatus> excludedStatuses) {
        return phone == null || phone.isBlank()
                ? List.of()
                : findByAnyLeadPhoneAndOrgIdAndStatusNotIn(
                        com.example.backend.owner.PhoneNumbers.spellings(phone),
                        orgId,
                        excludedStatuses);
    }

    @Query(
            "SELECT DISTINCT d FROM Dossier d WHERE (d.leadId IN (SELECT l.id FROM LeadEntity l"
                    + " WHERE LOWER(l.email) = LOWER(TRIM(:email))) OR d.contactId IN (SELECT c.id"
                    + " FROM ContactEntity c WHERE LOWER(c.email) = LOWER(TRIM(:email)) AND"
                    + " c.confidential = FALSE)) AND d.orgId = :orgId AND d.status NOT IN"
                    + " :excludedStatuses")
    List<Dossier> findByLeadEmailAndOrgIdAndStatusNotIn(
            @Param("email") String email,
            @Param("orgId") String orgId,
            @Param("excludedStatuses") List<DossierStatus> excludedStatuses);

    @Query("SELECT d FROM Dossier d LEFT JOIN FETCH d.parties WHERE d.id = :id")
    java.util.Optional<Dossier> findByIdWithParties(@Param("id") Long id);

    @EntityGraph(
            attributePaths = {"parties"},
            type = EntityGraph.EntityGraphType.FETCH)
    @Query("SELECT d FROM Dossier d WHERE d.id = :id")
    java.util.Optional<Dossier> findByIdWithRelations(@Param("id") Long id);

    default java.util.Optional<Dossier> findByIdWithAllRelations(Long id) {
        return findByIdWithRelations(id)
                .map(
                        dossier -> {
                            dossier.getAppointments().size();
                            return dossier;
                        });
    }

    List<Dossier> findByLeadPhone(String phone);

    List<Dossier> findByCaseType(String caseType);

    List<Dossier> findByStatusCode(String statusCode);

    @Query(
            "SELECT COUNT(d) FROM Dossier d WHERE d.annonceId = :annonceId AND d.createdAt >="
                    + " :startDate")
    Long countByAnnonceIdAndCreatedAtAfter(
            @Param("annonceId") Long annonceId, @Param("startDate") LocalDateTime startDate);

    Long countByStatusIn(List<DossierStatus> statuses);

    @Query("SELECT COUNT(d) FROM Dossier d WHERE d.status = :status AND d.createdAt >= :startDate")
    Long countByStatusAndCreatedAtAfter(
            @Param("status") DossierStatus status, @Param("startDate") LocalDateTime startDate);

    @Query(
            "SELECT COUNT(d) FROM Dossier d WHERE d.status = :status AND d.orgId = :orgId AND"
                    + " d.createdAt >= :startDate")
    Long countByStatusAndCreatedAtAfter(
            @Param("status") DossierStatus status,
            @Param("orgId") String orgId,
            @Param("startDate") LocalDateTime startDate);

    @Query(
            "SELECT COUNT(d) FROM Dossier d WHERE d.status = :status AND d.createdAt >= :startDate"
                    + " AND d.createdAt < :endDate")
    Long countByStatusAndCreatedAtBetween(
            @Param("status") DossierStatus status,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate);

    @Query(
            "SELECT COUNT(d) FROM Dossier d WHERE d.status IN :statuses AND d.createdAt >="
                    + " :startDate")
    Long countByStatusInAndCreatedAtAfter(
            @Param("statuses") List<DossierStatus> statuses,
            @Param("startDate") LocalDateTime startDate);

    @Query(
            "SELECT COUNT(d) FROM Dossier d WHERE d.status IN :statuses AND d.orgId = :orgId AND"
                    + " d.createdAt >= :startDate")
    Long countByStatusInAndCreatedAtAfter(
            @Param("statuses") List<DossierStatus> statuses,
            @Param("orgId") String orgId,
            @Param("startDate") LocalDateTime startDate);

    @Query(
            "SELECT COUNT(d) FROM Dossier d WHERE d.status IN :statuses AND d.createdAt >="
                    + " :startDate AND d.createdAt < :endDate")
    Long countByStatusInAndCreatedAtBetween(
            @Param("statuses") List<DossierStatus> statuses,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate);

    @Query(
            "SELECT COUNT(d) FROM Dossier d WHERE d.status IN :statuses AND d.orgId = :orgId AND"
                    + " d.createdAt >= :startDate AND d.createdAt < :endDate")
    Long countByStatusInAndCreatedAtBetween(
            @Param("statuses") List<DossierStatus> statuses,
            @Param("orgId") String orgId,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate);

    @Query("SELECT COUNT(d) FROM Dossier d WHERE d.status IN :statuses AND d.orgId = :orgId")
    Long countByStatusInAndOrgId(
            @Param("statuses") List<DossierStatus> statuses, @Param("orgId") String orgId);

    default Long getPendingCount() {
        return countByStatusIn(Arrays.asList(DossierStatus.NEW, DossierStatus.QUALIFIED));
    }

    default Long getPendingCountByOrgId(String orgId) {
        return countByStatusInAndOrgId(
                Arrays.asList(DossierStatus.NEW, DossierStatus.QUALIFIED), orgId);
    }

    List<Dossier> findByOrgIdAndCaseType(String orgId, String caseType);

    /** Couples (type de dossier, code de statut) présents dans l'agence. */
    @Query("SELECT DISTINCT d.caseType, d.statusCode FROM Dossier d WHERE d.orgId = :orgId")
    List<Object[]> findCaseTypeAndStatusCodes(@Param("orgId") String orgId);

    /** Dossiers arrivés dans l'agence entre deux instants (début inclus, fin exclue). */
    @Query(
            "SELECT COUNT(d) FROM Dossier d WHERE d.orgId = :orgId AND d.createdAt >= :from"
                    + " AND d.createdAt < :to")
    long countCreatedBetween(
            @Param("orgId") String orgId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    /** Dossiers créés entre deux instants et encore à l'un de ces statuts. */
    @Query(
            "SELECT COUNT(d) FROM Dossier d WHERE d.orgId = :orgId AND d.status IN :statuses"
                    + " AND d.createdAt >= :from AND d.createdAt < :to")
    long countCreatedBetweenWithStatus(
            @Param("orgId") String orgId,
            @Param("statuses") List<DossierStatus> statuses,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    /** Derniers dossiers d'un statut (tableau de bord, filtre « À traiter »). */
    Page<Dossier> findByStatus(DossierStatus status, Pageable pageable);

    /** Derniers dossiers attribués à un membre (tableau de bord, filtre « Assignés à moi »). */
    Page<Dossier> findByAssignedTo(String assignedTo, Pageable pageable);

    /** Agents déjà assignés dans l'agence : [identifiant, nom]. */
    @Query(
            "SELECT DISTINCT d.assignedTo, d.assignedToName FROM Dossier d WHERE d.orgId = :orgId"
                    + " AND d.assignedTo IS NOT NULL")
    List<Object[]> findDistinctAssigneesByOrgId(@Param("orgId") String orgId);

    /** Dernière attribution de chaque membre (tour de rôle de la distribution des leads). */
    @Query(
            "SELECT d.assignedTo, MAX(d.assignedAt) FROM Dossier d WHERE d.orgId = :orgId"
                    + " AND d.assignedTo IN :userIds GROUP BY d.assignedTo")
    List<Object[]> findLastAssignmentByAssignee(
            @Param("orgId") String orgId, @Param("userIds") java.util.Collection<String> userIds);

    /** Créateurs de dossiers dans l'agence. */
    @Query(
            "SELECT DISTINCT d.createdBy FROM Dossier d WHERE d.orgId = :orgId"
                    + " AND d.createdBy IS NOT NULL")
    List<String> findDistinctCreatorsByOrgId(@Param("orgId") String orgId);

    /** Dossiers en cours (ni gagnés ni perdus) par agent assigné : [assignedTo, nombre]. */
    @Query(
            "select d.assignedTo, count(d) from Dossier d where d.assignedTo is not null"
                    + " and d.status not in (com.example.backend.entity.enums.DossierStatus.WON,"
                    + " com.example.backend.entity.enums.DossierStatus.LOST)"
                    + " group by d.assignedTo")
    List<Object[]> countOpenByAssignee();

    /** Demandes reçues pour une annonce, les plus récentes d'abord. */
    java.util.List<Dossier> findByOrgIdAndAnnonceIdAndLeadSourceOrderByCreatedAtDesc(
            String orgId,
            Long annonceId,
            String leadSource,
            org.springframework.data.domain.Pageable page);

    /** Pièces qui interdisent d'archiver un dossier : la base les protège aussi (V236). */
    @Query(
            value =
                    "SELECT (SELECT COUNT(*) FROM fee_invoice_request WHERE dossier_id = :id) +"
                            + " (SELECT COUNT(*) FROM mandate WHERE dossier_id = :id) + (SELECT"
                            + " COUNT(*) FROM referral_attribution WHERE dossier_id = :id) + (SELECT"
                            + " COUNT(*) FROM lot_reservation WHERE dossier_id = :id)",
            nativeQuery = true)
    long countProofs(@Param("id") Long id);

    @Query(
            "SELECT COUNT(a) FROM AppointmentEntity a WHERE a.dossier.id = :id AND a.startTime >"
                    + " :now AND a.status IN"
                    + " (com.example.backend.entity.enums.AppointmentStatus.SCHEDULED,"
                    + " com.example.backend.entity.enums.AppointmentStatus.CONFIRMED)")
    long countUpcomingAppointments(@Param("id") Long id, @Param("now") java.time.LocalDateTime now);

    /** Dossiers d'un contact, archivés compris : sa fiche reste tant que l'un d'eux la cite. */
    @Query(value = "SELECT COUNT(*) FROM dossier WHERE contact_id = :contactId", nativeQuery = true)
    long countByContactWithArchived(@Param("contactId") Long contactId);

    /**
     * Dossiers gagnés de l'agence conclus sur cette annonce, le plus ancien d'abord. L'annonce
     * conclue est celle choisie à « Conclure la vente » (gardée sur l'affaire) : un acheteur entré
     * par une annonce peut en acheter une autre, ou un bien hors d'Atlas. Sans vente saisie, c'est
     * l'annonce du dossier.
     */
    @Query(
            "SELECT d.id FROM Dossier d LEFT JOIN OpportunityEntity o ON o.id = d.opportunityId"
                    + " WHERE d.orgId = :orgId AND d.status = :status"
                    + " AND ((o.finalPrice IS NOT NULL AND o.annonceId = :annonceId)"
                    + " OR (o.finalPrice IS NULL AND d.annonceId = :annonceId))"
                    + " ORDER BY d.id ASC")
    List<Long> findConcludedOnAnnonce(
            @Param("orgId") String orgId,
            @Param("annonceId") Long annonceId,
            @Param("status") DossierStatus status);
}
