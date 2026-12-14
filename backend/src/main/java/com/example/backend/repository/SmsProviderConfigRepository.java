package com.example.backend.repository;

import com.example.backend.entity.SmsProviderConfig;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SmsProviderConfigRepository extends JpaRepository<SmsProviderConfig, Long> {
    Optional<SmsProviderConfig> findByOrgId(String orgId);

    /** Mode de facturation posé par l'équipe Atlas (hors filtre d'organisation). */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query(
            "update SmsProviderConfig c set c.billingMode = :mode where c.orgId = :orgId")
    int updateBillingMode(
            @org.springframework.data.repository.query.Param("orgId") String orgId,
            @org.springframework.data.repository.query.Param("mode")
                    com.example.backend.messagequota.MessageBillingMode mode);

    /** Mode de facturation de l'agence, lisible par l'équipe Atlas (requête native, sans filtre). */
    @org.springframework.data.jpa.repository.Query(
            value = "select billing_mode from sms_provider_config where org_id = :orgId",
            nativeQuery = true)
    java.util.List<String> billingModes(
            @org.springframework.data.repository.query.Param("orgId") String orgId);
}
