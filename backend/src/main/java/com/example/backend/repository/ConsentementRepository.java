package com.example.backend.repository;

import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ConsentementRepository extends JpaRepository<ConsentementEntity, Long> {

    /**
     * Consentements qui valent pour un dossier (ADR 0015) : les siens et ceux que la même personne
     * a donnés ou retirés dans un autre dossier de l'agence. Le plus récent l'emporte.
     */
    String FOR_PERSON_OF_DOSSIER =
            " (c.dossier.id = :dossierId OR c.contactId IN (SELECT l.contactId FROM LeadEntity l,"
                + " Dossier dl WHERE dl.id = :dossierId AND l.id = dl.leadId) OR c.contactId IN"
                + " (SELECT o.contactId FROM ContactOpportunityEntity o, Dossier dm WHERE dm.id ="
                + " :dossierId AND o.opportunityId = dm.opportunityId AND o.propertyOwnerId IS NOT"
                + " NULL) OR c.contactId IN (SELECT pp.contactId FROM PartiePrenanteEntity pp WHERE"
                + " pp.dossier.id = :dossierId AND pp.role ="
                + " com.example.backend.entity.enums.PartiePrenanteRole.OWNER) OR c.contactId IN"
                + " (SELECT dc.contactId FROM Dossier dc WHERE dc.id = :dossierId)) ";

    @Query("SELECT c FROM ConsentementEntity c WHERE" + FOR_PERSON_OF_DOSSIER)
    List<ConsentementEntity> findByDossierId(@Param("dossierId") Long dossierId);

    @Query(
            "SELECT c FROM ConsentementEntity c WHERE"
                    + FOR_PERSON_OF_DOSSIER
                    + "ORDER BY c.updatedAt DESC, c.id DESC")
    List<ConsentementEntity> findByDossierIdOrderByUpdatedAtDesc(
            @Param("dossierId") Long dossierId);

    @Query(
            "SELECT c FROM ConsentementEntity c WHERE c.channel = :channel AND"
                    + FOR_PERSON_OF_DOSSIER
                    + "ORDER BY c.updatedAt DESC, c.id DESC")
    List<ConsentementEntity> findByDossierIdAndChannelOrderByUpdatedAtDesc(
            @Param("dossierId") Long dossierId, @Param("channel") ConsentementChannel channel);

    @Query(
            "SELECT c FROM ConsentementEntity c WHERE c.channel = :channel AND c.consentType ="
                    + " :consentType AND"
                    + FOR_PERSON_OF_DOSSIER
                    + "ORDER BY c.updatedAt DESC, c.id DESC")
    List<ConsentementEntity> findByDossierIdAndChannelAndConsentTypeOrderByUpdatedAtDesc(
            @Param("dossierId") Long dossierId,
            @Param("channel") ConsentementChannel channel,
            @Param("consentType") ConsentementType consentType);

    @Query("SELECT c FROM ConsentementEntity c WHERE" + FOR_PERSON_OF_DOSSIER)
    Page<ConsentementEntity> findByDossierId(@Param("dossierId") Long dossierId, Pageable pageable);

    @Query(
            "SELECT c FROM ConsentementEntity c WHERE c.channel = :channel AND"
                    + FOR_PERSON_OF_DOSSIER)
    Page<ConsentementEntity> findByDossierIdAndChannel(
            @Param("dossierId") Long dossierId,
            @Param("channel") ConsentementChannel channel,
            Pageable pageable);

    /**
     * Rattache à une personne les consentements recueillis dans ce dossier. Requête directe, sans
     * passer par l'entité : sa date de modification avancerait, et un ancien accord l'emporterait
     * sur un refus plus récent.
     */
    @Modifying(flushAutomatically = true)
    @Query(
            "UPDATE ConsentementEntity c SET c.contactId = :contactId, c.leadId = :leadId WHERE"
                    + " c.dossier.id = :dossierId")
    int attachToPerson(
            @Param("dossierId") Long dossierId,
            @Param("contactId") Long contactId,
            @Param("leadId") Long leadId);

    /** Avant de supprimer un dossier : la preuve reste sur la fiche de la personne. */
    @Modifying(flushAutomatically = true)
    @Query(
            "UPDATE ConsentementEntity c SET c.dossier = NULL WHERE c.dossier.id = :dossierId AND"
                    + " c.contactId IS NOT NULL")
    int keepWithoutDossier(@Param("dossierId") Long dossierId);

    /** Lead jamais converti, supprimé avec son dossier. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE ConsentementEntity c SET c.leadId = NULL WHERE c.leadId = :leadId")
    int forgetLead(@Param("leadId") Long leadId);

    List<ConsentementEntity> findByContactIdOrderByUpdatedAtDescIdDesc(Long contactId);

    boolean existsByContactId(Long contactId);

    List<ConsentementEntity> findByStatusAndExpiresAtBefore(
            ConsentementStatus status, LocalDateTime dateTime);

    List<ConsentementEntity> findByStatusAndExpiresAtBetween(
            ConsentementStatus status, LocalDateTime start, LocalDateTime end);
}
