package com.example.backend.pieces;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DossierPieceSeenRepository extends JpaRepository<DossierPieceSeenEntity, Long> {

    @Query("SELECT s FROM DossierPieceSeenEntity s WHERE s.dossierId = :dossierId")
    List<DossierPieceSeenEntity> findByDossierId(@Param("dossierId") Long dossierId);

    @Query(
            "SELECT s FROM DossierPieceSeenEntity s"
                    + " WHERE s.dossierId = :dossierId AND s.pieceCode = :code")
    Optional<DossierPieceSeenEntity> findByDossierIdAndCode(
            @Param("dossierId") Long dossierId, @Param("code") String code);

    @Query(
            "SELECT s.dossierId, s.pieceCode FROM DossierPieceSeenEntity s"
                    + " WHERE s.dossierId IN :ids")
    List<Object[]> codesByDossier(@Param("ids") Collection<Long> ids);
}
