package com.example.backend.repository;

import com.example.backend.entity.LeadScore;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface LeadScoreRepository extends JpaRepository<LeadScore, Long> {

    Optional<LeadScore> findByDossierId(Long dossierId);

    @Query("SELECT ls FROM LeadScore ls WHERE ls.dossierId IN :dossierIds")
    List<LeadScore> findByDossierIdIn(@Param("dossierIds") List<Long> dossierIds);

    /** Les meilleurs scores parmi les dossiers encore à qualifier ou à relancer. */
    @Query(
            "SELECT ls FROM LeadScore ls WHERE ls.orgId = :orgId AND ls.dossierId IN (SELECT d.id"
                    + " FROM Dossier d WHERE d.orgId = :orgId AND d.status IN"
                    + " (com.example.backend.entity.enums.DossierStatus.NEW,"
                    + " com.example.backend.entity.enums.DossierStatus.QUALIFYING,"
                    + " com.example.backend.entity.enums.DossierStatus.QUALIFIED))"
                    + " ORDER BY ls.totalScore DESC, ls.dossierId")
    List<LeadScore> findTopScoresByOrgId(@Param("orgId") String orgId, Pageable pageable);

    @Query(
            "SELECT ls FROM LeadScore ls WHERE ls.totalScore >= :minScore AND ls.orgId = :orgId ORDER BY ls.totalScore DESC")
    List<LeadScore> findByMinScoreAndOrgId(
            @Param("minScore") Integer minScore, @Param("orgId") String orgId);
}
