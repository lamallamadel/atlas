package com.example.backend.learning;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.MLPrediction;
import com.example.backend.entity.enums.DossierStatus;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Lectures du score de conversion (dossiers à noter, prédictions avec leur issue). */
public interface ConversionScoreQueries extends Repository<Dossier, Long> {

    /** Dossiers ouverts, observables (plus vieux que l'horizon) et assez récents pour compter. */
    @Query(
            "SELECT d.id, d.orgId FROM Dossier d WHERE d.status NOT IN :closed"
                    + " AND d.createdAt >= :from AND d.createdAt <= :to ORDER BY d.createdAt DESC")
    List<Object[]> findOpenCreatedBetween(
            @Param("closed") Collection<DossierStatus> closed,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            Pageable page);

    /** Dernière prédiction de chaque dossier : (dossier, version du modèle, date). */
    @Query(
            "SELECT p.dossierId, p.modelVersion, MAX(p.predictedAt) FROM MLPrediction p"
                    + " WHERE p.dossierId IN :ids GROUP BY p.dossierId, p.modelVersion")
    List<Object[]> findLastPredictions(@Param("ids") Collection<Long> ids);

    /** Prédictions qui ont reçu l'issue réelle de leur dossier (mesure en production). */
    @Query(
            "SELECT p FROM MLPrediction p WHERE p.orgId = :orgId AND p.actualOutcome IS NOT NULL"
                    + " AND p.outcomeRecordedAt >= :since")
    List<MLPrediction> findWithOutcome(
            @Param("orgId") String orgId, @Param("since") LocalDateTime since);
}
