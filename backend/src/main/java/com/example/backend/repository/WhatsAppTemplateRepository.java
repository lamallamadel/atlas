package com.example.backend.repository;

import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.TemplateStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Toujours avec l'agence : le webhook et les tâches de fond lisent sans filtre d'agence. */
@Repository
public interface WhatsAppTemplateRepository extends JpaRepository<WhatsAppTemplate, Long> {

    Optional<WhatsAppTemplate> findByOrgIdAndNameAndLanguage(
            String orgId, String name, String language);

    boolean existsByOrgIdAndName(String orgId, String name);

    List<WhatsAppTemplate> findByOrgIdOrderByTitleAscLanguageDesc(String orgId);

    List<WhatsAppTemplate> findByWhatsAppTemplateId(String whatsAppTemplateId);

    /** Verrouille le modèle : deux clics sur « Envoyer à Meta » ne l'envoient qu'une fois. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM WhatsAppTemplate t WHERE t.id = :id AND t.orgId = :orgId")
    Optional<WhatsAppTemplate> lock(@Param("id") Long id, @Param("orgId") String orgId);

    @Query("SELECT DISTINCT t.orgId FROM WhatsAppTemplate t WHERE t.status = :status")
    List<String> orgsWith(@Param("status") TemplateStatus status);
}
