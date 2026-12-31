package com.example.backend.pieces;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DossierPieceRuleRepository extends JpaRepository<DossierPieceRuleEntity, Long> {

    @Query(
            "SELECT r FROM DossierPieceRuleEntity r WHERE r.orgId = :orgId"
                    + " ORDER BY r.caseType, r.displayOrder, r.id")
    List<DossierPieceRuleEntity> findByOrg(@Param("orgId") String orgId);

    @Query(
            "SELECT r FROM DossierPieceRuleEntity r"
                    + " WHERE r.orgId = :orgId AND r.caseType = :caseType"
                    + " ORDER BY r.displayOrder, r.id")
    List<DossierPieceRuleEntity> findByOrgAndCaseType(
            @Param("orgId") String orgId, @Param("caseType") String caseType);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM DossierPieceRuleEntity r WHERE r.orgId = :orgId AND r.caseType = :caseType")
    int deleteByOrgAndCaseType(@Param("orgId") String orgId, @Param("caseType") String caseType);
}
