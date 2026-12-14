package com.example.backend.repository;

import com.example.backend.entity.WhatsAppProviderConfig;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface WhatsAppProviderConfigRepository
        extends JpaRepository<WhatsAppProviderConfig, Long> {
    Optional<WhatsAppProviderConfig> findByOrgId(String orgId);

    /** Numéro WhatsApp (phone_number_id) des webhooks Meta → organisation. */
    Optional<WhatsAppProviderConfig> findFirstByPhoneNumberIdAndEnabledTrue(String phoneNumberId);

    java.util.List<WhatsAppProviderConfig> findByPhoneNumberId(String phoneNumberId);

    /**
     * Mode de facturation posé par l'équipe Atlas pour une autre agence. Requête native : Hibernate
     * applique le filtre d'organisation aux mises à jour JPQL, qui ne toucheraient alors rien.
     */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query(
            value = "update whatsapp_provider_config set billing_mode = :mode where org_id = :orgId",
            nativeQuery = true)
    int updateBillingMode(
            @org.springframework.data.repository.query.Param("orgId") String orgId,
            @org.springframework.data.repository.query.Param("mode") String mode);

    /** Mode de facturation de l'agence, lisible par l'équipe Atlas (requête native, sans filtre). */
    @org.springframework.data.jpa.repository.Query(
            value = "select billing_mode from whatsapp_provider_config where org_id = :orgId",
            nativeQuery = true)
    java.util.List<String> billingModes(
            @org.springframework.data.repository.query.Param("orgId") String orgId);
}
