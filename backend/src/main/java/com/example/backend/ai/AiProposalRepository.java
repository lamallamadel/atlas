package com.example.backend.ai;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiProposalRepository extends JpaRepository<AiProposal, Long> {

    List<AiProposal> findByOrgIdAndDossierIdOrderByIdDesc(
            String orgId, Long dossierId, Pageable page);

    Optional<AiProposal> findFirstByOrgIdAndDossierIdAndKindOrderByIdDesc(
            String orgId, Long dossierId, String kind);

    List<AiProposal> findByOrgIdAndDossierIdAndStatus(String orgId, Long dossierId, String status);

    List<AiProposal> findByOrgIdAndAnnonceIdAndStatus(String orgId, Long annonceId, String status);
}
