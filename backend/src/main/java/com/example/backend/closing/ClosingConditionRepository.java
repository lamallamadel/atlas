package com.example.backend.closing;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClosingConditionRepository extends JpaRepository<ClosingConditionEntity, Long> {

    List<ClosingConditionEntity> findByDossierIdOrderByPositionAscIdAsc(Long dossierId);

    boolean existsByDossierId(Long dossierId);

    /** Conditions en attente dont l'échéance tombe un des jours de rappel (toutes agences). */
    List<ClosingConditionEntity> findByStatusAndRemindClientTrueAndDueDateIn(
            String status, Collection<LocalDate> dueDates);
}
