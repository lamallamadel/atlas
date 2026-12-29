package com.example.backend.repository;

import com.example.backend.entity.MessageEntity;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.MessageDirection;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface MessageRepository
        extends JpaRepository<MessageEntity, Long>, JpaSpecificationExecutor<MessageEntity> {

    /**
     * Les messages du dossier suivent son client principal (SF-03, D3). Requête native : les
     * messages d'un dossier archivé suivent aussi.
     */
    @Modifying(flushAutomatically = true)
    @Query(
            value =
                    "UPDATE message SET contact_id = :contactId WHERE dossier_id = :dossierId"
                            + " AND (contact_id IS NULL OR contact_id <> :contactId)",
            nativeQuery = true)
    int linkToContact(@Param("dossierId") Long dossierId, @Param("contactId") Long contactId);

    /** Messages qui citent ce contact, archivés compris : sa fiche reste tant qu'il y en a. */
    @Query(value = "SELECT COUNT(*) FROM message WHERE contact_id = :contactId", nativeQuery = true)
    long countByContactWithArchived(@Param("contactId") Long contactId);

    List<MessageEntity> findByContactIdOrderById(Long contactId);

    /** Premier message sortant de chaque dossier (indice de performance). */
    @Query(
            "SELECT m.dossier.id, MIN(m.timestamp) FROM MessageEntity m WHERE m.dossier.id IN :ids"
                    + " AND m.direction = com.example.backend.entity.enums.MessageDirection.OUTBOUND"
                    + " GROUP BY m.dossier.id")
    List<Object[]> findFirstOutbound(@Param("ids") java.util.Collection<Long> ids);

    @Query(
            "SELECT m FROM MessageEntity m LEFT JOIN FETCH m.dossier WHERE m.dossier.id = :dossierId "
                    + "AND (:channel IS NULL OR m.channel = :channel) "
                    + "AND (:direction IS NULL OR m.direction = :direction) "
                    // COALESCE plutôt que « :startDate IS NULL » : PostgreSQL ne sait pas typer
                    // un paramètre date nul (« could not determine data type of parameter »).
                    + "AND m.timestamp >= COALESCE(:startDate, m.timestamp) "
                    + "AND m.timestamp <= COALESCE(:endDate, m.timestamp)")
    List<MessageEntity> findByDossierIdWithFiltersUnpaged(
            @Param("dossierId") Long dossierId,
            @Param("channel") MessageChannel channel,
            @Param("direction") MessageDirection direction,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate);

    @EntityGraph(attributePaths = {"dossier"})
    @Query(
            value =
                    "SELECT m FROM MessageEntity m WHERE m.dossier.id = :dossierId "
                            + "AND (:channel IS NULL OR m.channel = :channel) "
                            + "AND (:direction IS NULL OR m.direction = :direction) "
                            + "AND m.timestamp >= COALESCE(:startDate, m.timestamp) "
                            + "AND m.timestamp <= COALESCE(:endDate, m.timestamp)",
            countQuery =
                    "SELECT COUNT(m) FROM MessageEntity m WHERE m.dossier.id = :dossierId "
                            + "AND (:channel IS NULL OR m.channel = :channel) "
                            + "AND (:direction IS NULL OR m.direction = :direction) "
                            + "AND m.timestamp >= COALESCE(:startDate, m.timestamp) "
                            + "AND m.timestamp <= COALESCE(:endDate, m.timestamp)")
    Page<MessageEntity> findByDossierIdWithFilters(
            @Param("dossierId") Long dossierId,
            @Param("channel") MessageChannel channel,
            @Param("direction") MessageDirection direction,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate,
            Pageable pageable);

    boolean existsByProviderMessageId(String providerMessageId);

    /**
     * Message du dossier dans ce sens depuis {@code after} (réponse saisie dans la conversation).
     */
    boolean existsByDossier_IdAndDirectionAndTimestampAfter(
            Long dossierId,
            com.example.backend.entity.enums.MessageDirection direction,
            LocalDateTime after);

    /** Fil d'une conversation de la plateforme (canal {@code IN_APP}), du plus ancien au récent. */
    List<MessageEntity> findByDossier_IdAndChannelOrderByTimestampAscIdAsc(
            Long dossierId, MessageChannel channel);

    long countByDossier_IdAndChannelAndDirectionAndTimestampAfter(
            Long dossierId,
            MessageChannel channel,
            MessageDirection direction,
            LocalDateTime after);

    long countByDossier_IdAndChannelAndDirection(
            Long dossierId, MessageChannel channel, MessageDirection direction);

    /** E-mails rattachés à un dossier (SF-17), du plus récent au plus ancien. */
    List<MessageEntity> findByDossier_IdAndChannelAndMailKeyIsNotNullOrderByTimestampDescIdDesc(
            Long dossierId, com.example.backend.entity.enums.MessageChannel channel);
}
