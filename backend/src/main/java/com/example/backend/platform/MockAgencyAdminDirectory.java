package com.example.backend.platform;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Mode mock (développement, démonstration, parcours) : pas d'annuaire. Le compte est simulé et
 * l'e-mail est annoncé comme non parti, ce qui est vrai.
 */
@Component
@ConditionalOnProperty(name = "atlas.security.mock-auth-enabled", havingValue = "true")
class MockAgencyAdminDirectory implements AgencyAdminDirectory {

    private static final Logger log = LoggerFactory.getLogger(MockAgencyAdminDirectory.class);

    @Override
    public String create(AdminAccount account) {
        String userId = "mock-" + UUID.randomUUID();
        log.warn("Compte administrateur simulé {} pour {}", userId, account.orgId());
        return userId;
    }

    @Override
    public boolean sendInvitation(String orgId, String userId) {
        return false;
    }

    @Override
    public void remove(String userId) {
        log.warn("Compte simulé {} retiré", userId);
    }
}
