package com.example.backend.repository;

import com.example.backend.entity.ClientAuthToken;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ClientAuthTokenRepository extends JpaRepository<ClientAuthToken, Long> {
    Optional<ClientAuthToken> findByTokenAndExpiresAtAfter(String token, LocalDateTime now);

    void deleteByExpiresAtBefore(LocalDateTime now);

    Optional<ClientAuthToken> findByToken(String tokenHash);

    java.util.List<ClientAuthToken> findByOrgIdAndDossierIdOrderByCreatedAtDesc(
            String orgId, Long dossierId);

    java.util.List<ClientAuthToken> findByOrgIdAndContactIdOrderByCreatedAtDesc(
            String orgId, Long contactId);

    boolean existsByContactId(Long contactId);

    /** Liens de l'espace client des contacts d'une liste de clients (page Clients et comptes). */
    java.util.List<ClientAuthToken> findByOrgIdAndContactIdIn(
            String orgId, java.util.Collection<Long> contactIds);

    /** Liens de l'espace client ouverts sur les dossiers des comptes d'une liste de clients. */
    java.util.List<ClientAuthToken> findByOrgIdAndDossierIdIn(
            String orgId, java.util.Collection<Long> dossierIds);
}
