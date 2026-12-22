package com.example.backend.brain;

import com.example.backend.llm.LlmBrainHeaders;
import com.example.backend.util.TenantContext;
import com.example.backend.brain.dto.BienScoreRequest;
import com.example.backend.brain.dto.BienScoreResponse;
import com.example.backend.brain.dto.ContractGenerateRequest;
import com.example.backend.brain.dto.ContractGenerateResponse;
import com.example.backend.brain.dto.DocumentVerifyRequest;
import com.example.backend.brain.dto.DocumentVerifyResponse;
import com.example.backend.brain.dto.DoublonResultDto;
import com.example.backend.brain.dto.DupliAnnonceDto;
import com.example.backend.brain.dto.FraudRequest;
import com.example.backend.brain.dto.FraudResponse;
import com.example.backend.brain.dto.MatchRequest;
import com.example.backend.brain.dto.MatchResponse;
import com.example.backend.brain.dto.NegoRequest;
import com.example.backend.brain.dto.NegoResponse;
import com.example.backend.brain.dto.ProposalRequest;
import com.example.backend.brain.dto.ProposalResponse;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

@Service
public class BrainClientService {

    private static final Logger log = LoggerFactory.getLogger(BrainClientService.class);
    private static final String API_KEY_HEADER = "X-API-Key";

    private final RestTemplate restTemplate;
    private final BrainProperties properties;
    private final LlmBrainHeaders llmHeaders;

    public BrainClientService(
            @Qualifier("brainRestTemplate") RestTemplate restTemplate,
            BrainProperties properties,
            LlmBrainHeaders llmHeaders) {
        this.restTemplate = restTemplate;
        this.properties = properties;
        this.llmHeaders = llmHeaders;
    }

    public Optional<BienScoreResponse> scoreAnnonce(BienScoreRequest request) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getScoring().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());

            ResponseEntity<BienScoreResponse> response =
                    restTemplate.postForEntity(
                            properties.getScoring().getBaseUrl() + "/api/scoring/bien",
                            new HttpEntity<>(request, headers),
                            BienScoreResponse.class);
            return Optional.ofNullable(response.getBody());
        } catch (Exception e) {
            log.warn("Scoring service unavailable: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public List<DoublonResultDto> detectDuplicates(List<DupliAnnonceDto> annonces) {
        return tryDetectDuplicates(annonces).orElse(List.of());
    }

    /**
     * Comme {@link #detectDuplicates}, mais distingue « aucun doublon » (liste vide) de « brain
     * injoignable » (Optional vide).
     */
    public Optional<List<DoublonResultDto>> tryDetectDuplicates(List<DupliAnnonceDto> annonces) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getDupli().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());

            ResponseEntity<DoublonResultDto[]> response =
                    restTemplate.postForEntity(
                            properties.getDupli().getBaseUrl() + "/api/dupli/verifier",
                            new HttpEntity<>(annonces, headers),
                            DoublonResultDto[].class);
            return Optional.of(
                    response.getBody() != null ? Arrays.asList(response.getBody()) : List.of());
        } catch (Exception e) {
            log.warn("Dupli service unavailable: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public Optional<FraudResponse> analyzeFraud(FraudRequest request) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getFraud().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());

            ResponseEntity<FraudResponse> response =
                    restTemplate.postForEntity(
                            properties.getFraud().getBaseUrl() + "/api/fraud/analyser",
                            new HttpEntity<>(request, headers),
                            FraudResponse.class);
            return Optional.ofNullable(response.getBody());
        } catch (Exception e) {
            log.warn("Fraud service unavailable: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public Optional<MatchResponse> calculateMatch(MatchRequest request) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getMatch().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());

            ResponseEntity<MatchResponse> response =
                    restTemplate.postForEntity(
                            properties.getMatch().getBaseUrl() + "/api/match/calculer",
                            new HttpEntity<>(request, headers),
                            MatchResponse.class);
            return Optional.ofNullable(response.getBody());
        } catch (Exception e) {
            log.warn("Match service unavailable: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Critères de recherche extraits de textes du client (notes, messages). Corps : {@code
     * {"textes": [{"source": ..., "texte": ...}]}}. Réponse : {@code criteres}, {@code preuves},
     * {@code moteur}.
     */
    @SuppressWarnings("unchecked")
    public Optional<Map<String, Object>> extractCriteria(Map<String, Object> body) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getMatch().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());
            ResponseEntity<Map> response =
                    restTemplate.postForEntity(
                            properties.getMatch().getBaseUrl() + "/api/match/extraire-criteres",
                            new HttpEntity<>(body, headers),
                            Map.class);
            return Optional.ofNullable((Map<String, Object>) response.getBody());
        } catch (Exception e) {
            log.warn("Criteria extraction unavailable: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Matching inverse : acheteurs correspondant à un bien. Corps : {@code bien}, {@code acheteurs}
     * [{client_id, criteres}], {@code seuil}. Réponse : {@code resultats} [{client_id, score_match,
     * raisons, alertes}].
     */
    @SuppressWarnings("unchecked")
    public Optional<Map<String, Object>> matchBuyers(Map<String, Object> body) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getMatch().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());
            ResponseEntity<Map> response =
                    restTemplate.postForEntity(
                            properties.getMatch().getBaseUrl() + "/api/match/acheteurs",
                            new HttpEntity<>(body, headers),
                            Map.class);
            return Optional.ofNullable((Map<String, Object>) response.getBody());
        } catch (Exception e) {
            log.warn("Buyer matching unavailable: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** Intention et disponibilités dans la réponse d'un client (brain /api/match/reponse). */
    @SuppressWarnings("unchecked")
    public Optional<Map<String, Object>> analyseReply(Map<String, Object> body) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getMatch().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());
            ResponseEntity<Map> response =
                    restTemplate.postForEntity(
                            properties.getMatch().getBaseUrl() + "/api/match/reponse",
                            new HttpEntity<>(body, headers),
                            Map.class);
            return Optional.ofNullable((Map<String, Object>) response.getBody());
        } catch (Exception e) {
            log.warn("Reply analysis unavailable: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** Brouillon de message proposant un bien à un acheteur (brain /api/match/proposition). */
    @SuppressWarnings("unchecked")
    public Optional<Map<String, Object>> generatePitch(Map<String, Object> body) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getMatch().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());
            ResponseEntity<Map> response =
                    restTemplate.postForEntity(
                            properties.getMatch().getBaseUrl() + "/api/match/proposition",
                            new HttpEntity<>(body, headers),
                            Map.class);
            return Optional.ofNullable((Map<String, Object>) response.getBody());
        } catch (Exception e) {
            log.warn("Pitch generation unavailable: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public Optional<ProposalResponse> generateProposal(ProposalRequest request) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getProposal().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());

            ResponseEntity<ProposalResponse> response =
                    restTemplate.postForEntity(
                            properties.getProposal().getBaseUrl() + "/api/proposal/generer",
                            new HttpEntity<>(request, headers),
                            ProposalResponse.class);
            return Optional.ofNullable(response.getBody());
        } catch (Exception e) {
            log.warn("Proposal service unavailable: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public Optional<NegoResponse> analyzeNego(NegoRequest request) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getNego().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());

            ResponseEntity<NegoResponse> response =
                    restTemplate.postForEntity(
                            properties.getNego().getBaseUrl() + "/api/nego/analyser",
                            new HttpEntity<>(request, headers),
                            NegoResponse.class);
            return Optional.ofNullable(response.getBody());
        } catch (Exception e) {
            log.warn("Nego service unavailable: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public Optional<DocumentVerifyResponse> verifyDocument(DocumentVerifyRequest request) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getDocument().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());

            ResponseEntity<DocumentVerifyResponse> response =
                    restTemplate.postForEntity(
                            properties.getDocument().getBaseUrl() + "/api/document/verify",
                            new HttpEntity<>(request, headers),
                            DocumentVerifyResponse.class);
            return Optional.ofNullable(response.getBody());
        } catch (Exception e) {
            log.warn("Document service unavailable (verify): {}", e.getMessage());
            return Optional.empty();
        }
    }

    public Optional<ContractGenerateResponse> generateContract(ContractGenerateRequest request) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getDocument().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());

            ResponseEntity<ContractGenerateResponse> response =
                    restTemplate.postForEntity(
                            properties.getDocument().getBaseUrl()
                                    + "/api/document/generate-contract",
                            new HttpEntity<>(request, headers),
                            ContractGenerateResponse.class);
            return Optional.ofNullable(response.getBody());
        } catch (Exception e) {
            log.warn("Document service unavailable (generate): {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** Réponse du brain pour les clauses : liste rédigée, ou vide si aucun LLM ne répond. */
    public record DraftedClauses(List<String> clauses, String engine) {}

    /** Un LLM est réglé côté brain (faux si le brain est injoignable). */
    public boolean clauseDraftingAvailable() {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getClauses().getApiKey());
            ResponseEntity<java.util.Map> response =
                    restTemplate.exchange(
                            properties.getClauses().getBaseUrl() + "/api/document/capabilities",
                            org.springframework.http.HttpMethod.GET,
                            new HttpEntity<>(headers),
                            java.util.Map.class);
            return response.getBody() != null
                    && Boolean.TRUE.equals(response.getBody().get("clauses"));
        } catch (Exception e) {
            log.debug("Document service unavailable (capabilities): {}", e.getMessage());
            return false;
        }
    }

    /**
     * Met en forme les points convenus en clauses (LLM du brain). Vide : pas de LLM, brain
     * injoignable ou réponse illisible.
     */
    public Optional<DraftedClauses> draftClauses(String points, String context) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(API_KEY_HEADER, properties.getClauses().getApiKey());
            headers.setContentType(MediaType.APPLICATION_JSON);
            llmHeaders.apply(headers, TenantContext.getOrgId());
            java.util.Map<String, Object> body = new java.util.HashMap<>();
            body.put("points", points);
            body.put("context", context);
            ResponseEntity<DraftedClauses> response =
                    restTemplate.postForEntity(
                            properties.getClauses().getBaseUrl() + "/api/document/draft-clauses",
                            new HttpEntity<>(body, headers),
                            DraftedClauses.class);
            DraftedClauses r = response.getBody();
            return r == null || r.clauses() == null || r.clauses().isEmpty()
                    ? Optional.empty()
                    : Optional.of(r);
        } catch (Exception e) {
            log.warn("Document service unavailable (clauses): {}", e.getMessage());
            return Optional.empty();
        }
    }
}
