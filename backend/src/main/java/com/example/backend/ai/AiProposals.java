package com.example.backend.ai;

import com.example.backend.assistant.AssistantActionRepository;
import com.example.backend.assistant.AssistantActions;
import com.example.backend.entity.Dossier;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Onglet « IA » d'un dossier : ce qu'Atlas propose, et la décision de l'agent. */
@Service
public class AiProposals {

    private static final int MAX = 50;

    public record View(
            Long id,
            String kind,
            String status,
            String reason,
            Map<String, Object> content,
            Long annonceId,
            LocalDateTime createdAt,
            String decidedBy,
            LocalDateTime decidedAt) {}

    /**
     * @param enabled l'agence a allumé l'IA
     * @param actions cartes d'Atlas IA de l'utilisateur sur ce dossier
     */
    public record Overview(
            boolean enabled, List<View> proposals, List<AssistantActions.ActionView> actions) {}

    private final AiProposalRepository proposals;
    private final DossierRepository dossiers;
    private final AiSettings settings;
    private final AssistantActionRepository cards;
    private final AssistantActions assistant;
    private final ObjectMapper json = new ObjectMapper();

    public AiProposals(
            AiProposalRepository proposals,
            DossierRepository dossiers,
            AiSettings settings,
            AssistantActionRepository cards,
            AssistantActions assistant) {
        this.proposals = proposals;
        this.dossiers = dossiers;
        this.settings = settings;
        this.cards = cards;
        this.assistant = assistant;
    }

    @Transactional(readOnly = true)
    public Overview of(Long dossierId) {
        Dossier d = require(dossierId);
        return new Overview(
                settings.available(d.getOrgId()),
                proposals
                        .findByOrgIdAndDossierIdOrderByIdDesc(
                                d.getOrgId(), dossierId, PageRequest.of(0, MAX))
                        .stream()
                        .map(this::view)
                        .toList(),
                CurrentUser.id()
                        .map(
                                user ->
                                        cards
                                                .findByDossierIdAndUserIdOrderByIdDesc(
                                                        dossierId, user, PageRequest.of(0, MAX))
                                                .stream()
                                                .map(assistant::view)
                                                .toList())
                        .orElse(List.of()));
    }

    /** L'agent reprend la proposition (elle remplit alors son écran) ou l'écarte. */
    @Transactional
    public View decide(Long dossierId, Long id, boolean accept) {
        require(dossierId);
        AiProposal p =
                proposals
                        .findById(id)
                        .filter(x -> dossierId.equals(x.getDossierId()))
                        .filter(x -> x.getOrgId().equals(TenantContext.getOrgId()))
                        .orElseThrow(() -> new EntityNotFoundException("Proposition introuvable"));
        if (!AiProposal.PROPOSED.equals(p.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Cette proposition a déjà été traitée.");
        }
        p.setStatus(accept ? AiProposal.ACCEPTED : AiProposal.DISMISSED);
        p.setDecidedBy(CurrentUser.id().orElse(null));
        p.setDecidedAt(LocalDateTime.now());
        p.setUpdatedAt(LocalDateTime.now());
        return view(proposals.save(p));
    }

    /** Une seule proposition en attente par genre : la nouvelle remplace l'ancienne. */
    @Transactional
    public void propose(
            String org,
            Long dossierId,
            String kind,
            String reason,
            Map<String, Object> content,
            Long annonceId) {
        AiProposal p =
                proposals.findByOrgIdAndDossierIdAndStatus(org, dossierId, AiProposal.PROPOSED)
                        .stream()
                        .filter(x -> kind.equals(x.getKind()))
                        .findFirst()
                        .orElseGet(AiProposal::new);
        LocalDateTime now = LocalDateTime.now();
        if (p.getId() == null) {
            p.setOrgId(org);
            p.setDossierId(dossierId);
            p.setKind(kind);
        }
        p.setCreatedAt(now);
        p.setUpdatedAt(now);
        p.setReason(reason);
        try {
            p.setContent(json.writeValueAsString(content));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        p.setAnnonceId(annonceId);
        proposals.save(p);
    }

    Map<String, Object> read(AiProposal p) {
        try {
            return json.readValue(p.getContent(), new TypeReference<Map<String, Object>>() {});
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }

    private View view(AiProposal p) {
        return new View(
                p.getId(),
                p.getKind(),
                p.getStatus(),
                p.getReason(),
                read(p),
                p.getAnnonceId(),
                p.getCreatedAt(),
                p.getDecidedBy(),
                p.getDecidedAt());
    }

    private Dossier require(Long id) {
        return dossiers
                .findById(id)
                .filter(d -> d.getOrgId().equals(TenantContext.getOrgId()))
                .orElseThrow(() -> new EntityNotFoundException("Dossier not found with id: " + id));
    }
}
