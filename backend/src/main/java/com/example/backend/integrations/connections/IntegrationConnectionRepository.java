package com.example.backend.integrations.connections;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntegrationConnectionRepository
        extends JpaRepository<IntegrationConnection, Long> {

    /** Connexions personnelles d'un membre (filtre d'agence actif). */
    List<IntegrationConnection> findByOrgIdAndUserIdOrderByIdAsc(String orgId, String userId);

    List<IntegrationConnection> findByOrgIdAndScopeLevelOrderByIdAsc(
            String orgId, ScopeLevel scope);

    List<IntegrationConnection> findByOrgIdOrderByIdAsc(String orgId);

    /** R-INT-03 : ce compte est-il déjà relié dans l'agence pour ce produit ? */
    Optional<IntegrationConnection> findByOrgIdAndProviderAndAccountIdAndProduct(
            String orgId,
            IntegrationProvider provider,
            String accountId,
            IntegrationProduct product);

    List<IntegrationConnection> findByOrgIdAndProviderAndProduct(
            String orgId, IntegrationProvider provider, IntegrationProduct product);

    /** Tâche planifiée : connexions restées dans un état depuis avant {@code before}. */
    List<IntegrationConnection> findByStatusAndStatusSinceBefore(
            ConnectionStatus status, LocalDateTime before);
}
