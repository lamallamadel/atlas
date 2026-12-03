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
}
