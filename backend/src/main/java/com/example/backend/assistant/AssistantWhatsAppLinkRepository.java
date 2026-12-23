package com.example.backend.assistant;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Lectures avec l'agence explicite : la réception d'un message WhatsApp n'a pas de session. */
public interface AssistantWhatsAppLinkRepository
        extends JpaRepository<AssistantWhatsAppLink, Long> {

    Optional<AssistantWhatsAppLink> findByOrgIdAndUserId(String orgId, String userId);

    Optional<AssistantWhatsAppLink> findByOrgIdAndCodeHash(String orgId, String codeHash);

    List<AssistantWhatsAppLink> findByOrgIdAndPhoneIn(String orgId, Collection<String> phones);
}
