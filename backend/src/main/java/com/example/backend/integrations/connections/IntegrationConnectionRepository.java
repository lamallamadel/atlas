package com.example.backend.integrations.connections;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /** Toutes agences confondues (équipe Atlas) : connexions d'une application encore ouvertes. */
    List<IntegrationConnection> findByProviderAndProductAndStatusNot(
            IntegrationProvider provider, IntegrationProduct product, ConnectionStatus status);

    /** Connexions d'un membre pour un produit (agenda), filtre d'agence actif. */
    List<IntegrationConnection> findByOrgIdAndUserIdAndProductOrderByStatusSinceDesc(
            String orgId, String userId, IntegrationProduct product);

    /** Synchronisation planifiée d'un produit : connexions dans ces états, toutes agences. */
    List<IntegrationConnection> findByProductAndStatusIn(
            IntegrationProduct product, java.util.Collection<ConnectionStatus> statuses);

    /** Tâche planifiée : connexions restées dans un état depuis avant {@code before}. */
    List<IntegrationConnection> findByStatusAndStatusSinceBefore(
            ConnectionStatus status, LocalDateTime before);

    /** Agences ayant une connexion personnelle avec des jetons (balayage des départs). */
    @Query(
            "select distinct c.orgId from IntegrationConnection c where c.scopeLevel ="
                    + " com.example.backend.integrations.connections.ScopeLevel.USER and"
                    + " (c.accessToken is not null or c.refreshToken is not null)")
    List<String> findOrgIdsWithPersonalTokens();

    /** Membres d'une agence ayant une connexion personnelle avec des jetons. */
    @Query(
            "select distinct c.userId from IntegrationConnection c where c.orgId = :orgId and"
                    + " c.scopeLevel = com.example.backend.integrations.connections.ScopeLevel.USER"
                    + " and (c.accessToken is not null or c.refreshToken is not null)")
    List<String> findUserIdsWithPersonalTokens(@Param("orgId") String orgId);
}
