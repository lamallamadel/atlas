package com.example.backend.assistant;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import java.time.LocalDateTime;
import java.util.Collection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Lectures de l'accueil et de l'outil {@code mes_relances}, en JPQL : le filtre d'agence et « mes
 * dossiers » s'appliquent comme aux autres lectures de dossiers.
 */
public interface AssistantWorkQueries extends Repository<Dossier, Long> {

    /**
     * Dossiers ouverts de l'utilisateur sans activité depuis {@code before} (sans activité du tout
     * : depuis leur création), les plus anciens d'abord.
     */
    @Query(
            "SELECT d FROM Dossier d WHERE d.assignedTo = :user AND d.status IN :open"
                    + " AND COALESCE((SELECT MAX(a.createdAt) FROM ActivityEntity a WHERE a.dossier = d),"
                    + " d.createdAt) < :before ORDER BY d.updatedAt ASC")
    Page<Dossier> waitingForFollowUp(
            @Param("user") String user,
            @Param("open") Collection<DossierStatus> open,
            @Param("before") LocalDateTime before,
            Pageable page);

    /** Nouveaux dossiers confiés à l'utilisateur ou encore à attribuer. */
    @Query(
            "SELECT d FROM Dossier d WHERE d.status = :status"
                    + " AND (d.assignedTo = :user OR d.assignedTo IS NULL) ORDER BY d.createdAt DESC")
    Page<Dossier> newFor(
            @Param("user") String user, @Param("status") DossierStatus status, Pageable page);

    /** Dernière activité d'un dossier, ou null. */
    @Query("SELECT MAX(a.createdAt) FROM ActivityEntity a WHERE a.dossier.id = :dossierId")
    LocalDateTime lastActivity(@Param("dossierId") Long dossierId);

    /** Noms de clients qui commencent par {@code prefix} (en minuscules, suivi de %). */
    @Query(
            "SELECT d.leadName FROM Dossier d WHERE d.leadName IS NOT NULL AND LOWER(d.leadName)"
                    + " LIKE :prefix ORDER BY d.updatedAt DESC")
    java.util.List<String> namesStartingWith(@Param("prefix") String prefix, Pageable page);
}
