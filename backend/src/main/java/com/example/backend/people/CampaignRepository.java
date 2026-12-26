package com.example.backend.people;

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

    /** Leads venus d'une campagne ; le statut est celui de leur dossier. */
    interface Figures {
        Long getCampaignId();

        long getLeads();

        long getQualified();

        long getWon();
    }

    @Query(
            "SELECT l.campaignId AS campaignId, COUNT(d.id) AS leads, SUM(CASE WHEN d.opportunityId"
                + " IS NOT NULL THEN 1 ELSE 0 END) AS qualified, SUM(CASE WHEN d.status ="
                + " com.example.backend.entity.enums.DossierStatus.WON THEN 1 ELSE 0 END) AS won"
                + " FROM Dossier d, LeadEntity l WHERE d.leadId = l.id AND d.orgId = :orgId AND"
                + " l.campaignId IN :ids GROUP BY l.campaignId")
    List<Figures> figures(@Param("orgId") String orgId, @Param("ids") List<Long> ids);
}
