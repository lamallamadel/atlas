package com.example.backend.platform;

import com.example.backend.repository.OrganizationRepository;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Organisations suspendues par l'équipe Atlas (SF-26). Lecture directe à chaque appel, sans cache :
 * une suspension agit à la requête suivante, sur toutes les instances.
 */
@Component
public class SuspendedOrganizations {

    private final OrganizationRepository organizations;

    public SuspendedOrganizations(OrganizationRepository organizations) {
        this.organizations = organizations;
    }

    public boolean isSuspended(String orgId) {
        return orgId != null && organizations.existsByOrgIdAndSuspendedAtIsNotNull(orgId);
    }

    /** Identifiants à masquer ; presque toujours vide. */
    public Set<String> orgIds() {
        return organizations.findSuspendedOrgIds();
    }
}
