package com.example.backend.people;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CampaignRepository extends JpaRepository<CampaignEntity, Long> {

    @Query(
            "SELECT c FROM CampaignEntity c WHERE c.orgId = :orgId AND LOWER(c.name) LIKE :q ESCAPE"
                    + " '\\' ORDER BY c.startsOn DESC NULLS LAST, c.id DESC")
    Page<CampaignEntity> search(
            @Param("orgId") String orgId, @Param("q") String q, Pageable pageable);

    /** Campagnes en cours ou à venir : celles que la limite du niveau compte. */
    @Query(
            "SELECT COUNT(c) FROM CampaignEntity c WHERE c.orgId = :orgId AND (c.endsOn IS NULL OR"
                    + " c.endsOn >= :today)")
    long countOpen(@Param("orgId") String orgId, @Param("today") java.time.LocalDate today);

    /** Leads venus d'une campagne ; le statut est celui de leur dossier. */
    interface Figures {
        Long getCampaignId();

        long getLeads();

        long getQualified();

        long getWon();

        long getLost();
    }

    @Query(
            "SELECT l.campaignId AS campaignId, COUNT(d.id) AS leads, SUM(CASE WHEN d.opportunityId"
                    + " IS NOT NULL THEN 1 ELSE 0 END) AS qualified, SUM(CASE WHEN d.status ="
                    + " com.example.backend.entity.enums.DossierStatus.WON THEN 1 ELSE 0 END) AS won,"
                    + " SUM(CASE WHEN d.status ="
                    + " com.example.backend.entity.enums.DossierStatus.LOST THEN 1 ELSE 0 END) AS lost"
                    + " FROM Dossier d, LeadEntity l WHERE d.leadId = l.id AND d.orgId = :orgId AND"
                    + " l.campaignId IN :ids GROUP BY l.campaignId")
    List<Figures> figures(@Param("orgId") String orgId, @Param("ids") List<Long> ids);

    String LEADS =
            " FROM Dossier d, LeadEntity l WHERE d.leadId = l.id AND d.orgId = :orgId AND"
                    + " l.campaignId = :id";
    String NEWEST = " ORDER BY d.createdAt DESC, d.id DESC";

    /** Dossiers venus d'une campagne, du plus récent au plus ancien. */
    @Query(value = "SELECT d" + LEADS + NEWEST, countQuery = "SELECT COUNT(d.id)" + LEADS)
    Page<Dossier> leads(@Param("orgId") String orgId, @Param("id") Long id, Pageable pageable);

    @Query(
            value = "SELECT d" + LEADS + " AND d.opportunityId IS NOT NULL" + NEWEST,
            countQuery = "SELECT COUNT(d.id)" + LEADS + " AND d.opportunityId IS NOT NULL")
    Page<Dossier> qualifiedLeads(
            @Param("orgId") String orgId, @Param("id") Long id, Pageable pageable);

    @Query(
            value = "SELECT d" + LEADS + " AND d.status = :status" + NEWEST,
            countQuery = "SELECT COUNT(d.id)" + LEADS + " AND d.status = :status")
    Page<Dossier> leadsIn(
            @Param("orgId") String orgId,
            @Param("id") Long id,
            @Param("status") DossierStatus status,
            Pageable pageable);

    /** Leads d'une campagne à une étape de leur dossier. */
    interface StepCount {
        String getStatusCode();

        DossierStatus getStatus();

        long getLeads();
    }

    @Query(
            "SELECT d.statusCode AS statusCode, d.status AS status, COUNT(d.id) AS leads"
                    + LEADS
                    + " GROUP BY d.statusCode, d.status")
    List<StepCount> steps(@Param("orgId") String orgId, @Param("id") Long id);

    /** Leads d'une campagne suivis par un agent ; sans agent, les deux noms sont vides. */
    interface AgentCount {
        String getAgentId();

        String getAgentName();

        long getLeads();

        long getQualified();

        long getWon();
    }

    @Query(
            "SELECT d.assignedTo AS agentId, d.assignedToName AS agentName, COUNT(d.id) AS leads,"
                    + " SUM(CASE WHEN d.opportunityId IS NOT NULL THEN 1 ELSE 0 END) AS qualified,"
                    + " SUM(CASE WHEN d.status = com.example.backend.entity.enums.DossierStatus.WON"
                    + " THEN 1 ELSE 0 END) AS won"
                    + LEADS
                    + " GROUP BY d.assignedTo, d.assignedToName")
    List<AgentCount> agents(@Param("orgId") String orgId, @Param("id") Long id);
}
