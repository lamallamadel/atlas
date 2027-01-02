package com.example.backend.repository;

import com.example.backend.entity.PartiePrenanteEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface PartiePrenanteRepository extends JpaRepository<PartiePrenanteEntity, Long> {
    List<PartiePrenanteEntity> findByDossierId(Long dossierId);

    /** Rôles passés compris : l'historique garde la fiche. */
    @Query(
            value = "SELECT COUNT(*) FROM partie_prenante WHERE contact_id = :contactId",
            nativeQuery = true)
    long countByContact(@Param("contactId") Long contactId);

    /** Dossiers où ce contact tient ou a tenu un rôle. */
    @Query(
            value =
                    "SELECT COUNT(DISTINCT dossier_id) FROM partie_prenante WHERE contact_id ="
                            + " :contactId",
            nativeQuery = true)
    long countDossiersByContact(@Param("contactId") Long contactId);

    /**
     * Les rôles clos avant la qualification étaient ceux de la personne du dossier, alors sans
     * fiche. L'entité ne lit pas les rôles clos : SQL natif, agence explicite.
     */
    @Modifying
    @Query(
            value =
                    "UPDATE partie_prenante SET contact_id = :contactId WHERE org_id = :orgId AND"
                            + " dossier_id = :dossierId AND contact_id IS NULL AND ended_at IS NOT"
                            + " NULL",
            nativeQuery = true)
    int linkPastRoles(
            @Param("orgId") String orgId,
            @Param("dossierId") Long dossierId,
            @Param("contactId") Long contactId);

    /**
     * Rôles d'un contact, en cours et passés : dossier, rôle, début, fin. SQL natif, donc agence et
     * périmètre explicites ({@code userId} : agent limité à ses dossiers, sinon null).
     */
    @Query(
            value =
                    "SELECT * FROM (SELECT p.dossier_id, p.role, p.started_at, p.ended_at FROM"
                        + " partie_prenante p WHERE p.org_id = :orgId AND p.contact_id = :contactId"
                        + " UNION SELECT dc.id, CASE WHEN dc.case_type IN ('CRM_MANDATE_SALE',"
                        + " 'CRM_MANDATE_RENT') THEN 'OWNER' WHEN dc.case_type = 'CRM_LEAD_RENT'"
                        + " THEN 'TENANT' WHEN dc.case_type LIKE 'CRM_LEAD_B2B%' THEN 'PROSPECT'"
                        + " ELSE 'BUYER' END, co.created_at, CAST(NULL AS TIMESTAMP) FROM"
                        + " contact_opportunity co JOIN dossier dc ON dc.opportunity_id ="
                        + " co.opportunity_id WHERE co.org_id = :orgId AND co.contact_id ="
                        + " :contactId AND NOT EXISTS (SELECT 1 FROM partie_prenante x WHERE"
                        + " x.dossier_id = dc.id AND x.contact_id = co.contact_id AND x.ended_at IS"
                        + " NULL)) r WHERE r.dossier_id IN (SELECT d.id FROM dossier d WHERE"
                        + " d.archived_at IS NULL AND d.org_id = :orgId AND (CAST(:userId AS"
                        + " VARCHAR) IS NULL OR d.assigned_to IS NULL OR d.assigned_to ="
                        + " CAST(:userId AS VARCHAR))) ORDER BY r.started_at DESC",
            nativeQuery = true)
    List<Object[]> rolesOf(
            @Param("orgId") String orgId,
            @Param("contactId") Long contactId,
            @Param("userId") String userId);

    @Query(
            "SELECT p FROM PartiePrenanteEntity p WHERE LOWER(p.email) = LOWER(:email) AND p.orgId"
                    + " = :orgId")
    List<PartiePrenanteEntity> findByEmailAndOrgId(
            @Param("email") String email, @Param("orgId") String orgId);
}
