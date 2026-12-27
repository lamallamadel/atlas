package com.example.backend.service;

import com.example.backend.dto.SearchResponseDto;
import com.example.backend.dto.SearchResultDto;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.search.AnnonceDocument;
import com.example.backend.entity.search.DossierDocument;
import com.example.backend.repository.search.AnnonceSearchRepository;
import com.example.backend.repository.search.DossierSearchRepository;
import com.example.backend.security.DossierScope;
import com.example.backend.util.TenantContext;
import java.util.*;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.query.Criteria;
import org.springframework.data.elasticsearch.core.query.CriteriaQuery;
import org.springframework.data.elasticsearch.core.query.Query;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "elasticsearch.enabled", havingValue = "true", matchIfMissing = false)
public class SearchService {

    private static final Logger logger = LoggerFactory.getLogger(SearchService.class);

    @Autowired(required = false)
    private ElasticsearchOperations elasticsearchOperations;

    @Autowired(required = false)
    private AnnonceSearchRepository annonceSearchRepository;

    @Autowired(required = false)
    private DossierSearchRepository dossierSearchRepository;

    /**
     * Recherche par le moteur ; vide s'il est absent, en panne, ou si l'agent ne voit que ses
     * dossiers (l'index ignore l'agent assigné) : l'appelant cherche alors en base ({@link
     * DatabaseSearchService}).
     */
    public Optional<SearchResponseDto> search(
            String query, String type, Map<String, Object> filters, int page, int size) {
        if (!isElasticsearchAvailable() || DossierScope.isRestricted()) {
            return Optional.empty();
        }
        try {
            return Optional.of(
                    searchWithElasticsearch(
                            query, type, filters, TenantContext.getOrgId(), page, size));
        } catch (Exception e) {
            logger.warn("Elasticsearch search failed, searching the database: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private SearchResponseDto searchWithElasticsearch(
            String query,
            String type,
            Map<String, Object> filters,
            String orgId,
            int page,
            int size) {
        List<SearchResultDto> results = new ArrayList<>();
        long totalHits = 0;

        if (type == null || type.equalsIgnoreCase("annonce")) {
            SearchHits<AnnonceDocument> annonceHits =
                    searchAnnonces(query, filters, orgId, page, size);
            results.addAll(convertAnnonceHits(annonceHits));
            totalHits += annonceHits.getTotalHits();
        }

        if (type == null || type.equalsIgnoreCase("dossier")) {
            SearchHits<DossierDocument> dossierHits =
                    searchDossiers(query, filters, orgId, page, size);
            results.addAll(convertDossierHits(dossierHits));
            totalHits += dossierHits.getTotalHits();
        }

        results.sort((a, b) -> Double.compare(b.getRelevanceScore(), a.getRelevanceScore()));
        if (results.size() > size) {
            results = results.subList(0, size);
        }

        return new SearchResponseDto(results, totalHits, true);
    }

    private SearchHits<AnnonceDocument> searchAnnonces(
            String query, Map<String, Object> filters, String orgId, int page, int size) {
        Criteria criteria = new Criteria("orgId").is(orgId);

        if (query != null && !query.isBlank()) {
            Criteria queryCriteria =
                    new Criteria()
                            // Spring Data Elasticsearch Criteria.fuzzy(..) takes a single term.
                            // Earlier versions accepted an additional float parameter; keep
                            // compatibility
                            // with current dependency versions by using the supported signature.
                            .or("title")
                            .fuzzy(query)
                            .or("description")
                            .fuzzy(query)
                            .or("address")
                            .fuzzy(query);
            criteria = criteria.and(queryCriteria);
        }

        if (filters != null) {
            if (filters.containsKey("status")) {
                criteria = criteria.and(new Criteria("status").is(filters.get("status")));
            }
            if (filters.containsKey("city")) {
                criteria = criteria.and(new Criteria("city").is(filters.get("city")));
            }
            if (filters.containsKey("type")) {
                criteria = criteria.and(new Criteria("type").is(filters.get("type")));
            }
        }

        Query searchQuery = new CriteriaQuery(criteria).setPageable(PageRequest.of(page, size));
        return elasticsearchOperations.search(searchQuery, AnnonceDocument.class);
    }

    private SearchHits<DossierDocument> searchDossiers(
            String query, Map<String, Object> filters, String orgId, int page, int size) {
        Criteria criteria = new Criteria("orgId").is(orgId);

        if (query != null && !query.isBlank()) {
            Criteria queryCriteria =
                    new Criteria().or("leadName").fuzzy(query).or("notes").fuzzy(query);
            criteria = criteria.and(queryCriteria);
        }

        if (filters != null) {
            if (filters.containsKey("status")) {
                criteria = criteria.and(new Criteria("status").is(filters.get("status")));
            }
            if (filters.containsKey("source")) {
                criteria = criteria.and(new Criteria("source").is(filters.get("source")));
            }
        }

        Query searchQuery = new CriteriaQuery(criteria).setPageable(PageRequest.of(page, size));
        return elasticsearchOperations.search(searchQuery, DossierDocument.class);
    }

    private List<SearchResultDto> convertAnnonceHits(SearchHits<AnnonceDocument> hits) {
        return hits.getSearchHits().stream()
                .map(
                        hit -> {
                            AnnonceDocument doc = hit.getContent();
                            return new SearchResultDto(
                                    doc.getId(),
                                    "annonce",
                                    doc.getTitle(),
                                    doc.getDescription(),
                                    (double) hit.getScore(),
                                    doc.getCreatedAt(),
                                    doc.getUpdatedAt());
                        })
                .collect(Collectors.toList());
    }

    private List<SearchResultDto> convertDossierHits(SearchHits<DossierDocument> hits) {
        return hits.getSearchHits().stream()
                .map(
                        hit -> {
                            DossierDocument doc = hit.getContent();
                            String title =
                                    "Dossier - "
                                            + (doc.getLeadName() != null
                                                    ? doc.getLeadName()
                                                    : "No name");
                            return new SearchResultDto(
                                    doc.getId(),
                                    "dossier",
                                    title,
                                    doc.getNotes(),
                                    (double) hit.getScore(),
                                    doc.getCreatedAt(),
                                    doc.getUpdatedAt());
                        })
                .collect(Collectors.toList());
    }

    private boolean isElasticsearchAvailable() {
        return elasticsearchOperations != null
                && annonceSearchRepository != null
                && dossierSearchRepository != null;
    }

    public void indexAnnonce(Annonce annonce) {
        if (!isElasticsearchAvailable()) {
            return;
        }

        try {
            AnnonceDocument doc = new AnnonceDocument();
            doc.setId(annonce.getId());
            doc.setOrgId(annonce.getOrgId());
            doc.setTitle(annonce.getTitle());
            doc.setDescription(annonce.getDescription());
            doc.setAddress(annonce.getAddress());
            doc.setCategory(annonce.getCategory());
            doc.setType(annonce.getType() != null ? annonce.getType().name() : null);
            doc.setCity(annonce.getCity());
            doc.setSurface(annonce.getSurface());
            doc.setPrice(annonce.getPrice());
            doc.setCurrency(annonce.getCurrency());
            doc.setStatus(annonce.getStatus() != null ? annonce.getStatus().name() : null);
            doc.setCreatedAt(annonce.getCreatedAt());
            doc.setUpdatedAt(annonce.getUpdatedAt());

            annonceSearchRepository.save(doc);
        } catch (Exception e) {
            logger.warn("Failed to index annonce {}: {}", annonce.getId(), e.getMessage());
        }
    }

    public void indexDossier(Dossier dossier) {
        if (!isElasticsearchAvailable()) {
            return;
        }

        try {
            DossierDocument doc = new DossierDocument();
            doc.setId(dossier.getId());
            doc.setOrgId(dossier.getOrgId());
            doc.setLeadName(dossier.getLeadName());
            doc.setLeadPhone(dossier.getLeadPhone());
            doc.setNotes(dossier.getNotes());
            doc.setStatus(dossier.getStatus() != null ? dossier.getStatus().name() : null);
            doc.setCaseType(dossier.getCaseType());
            doc.setStatusCode(dossier.getStatusCode());
            doc.setLossReason(dossier.getLossReason());
            doc.setWonReason(dossier.getWonReason());
            doc.setSource(dossier.getSource() != null ? dossier.getSource().name() : null);
            doc.setLeadSource(dossier.getLeadSource());
            doc.setScore(dossier.getScore());
            doc.setAnnonceId(dossier.getAnnonceId());
            doc.setCreatedAt(dossier.getCreatedAt());
            doc.setUpdatedAt(dossier.getUpdatedAt());

            dossierSearchRepository.save(doc);
        } catch (Exception e) {
            logger.warn("Failed to index dossier {}: {}", dossier.getId(), e.getMessage());
        }
    }

    public void deleteAnnonceIndex(Long id) {
        if (!isElasticsearchAvailable()) {
            return;
        }

        try {
            annonceSearchRepository.deleteById(id);
        } catch (Exception e) {
            logger.warn("Failed to delete annonce index {}: {}", id, e.getMessage());
        }
    }

    public void deleteDossierIndex(Long id) {
        if (!isElasticsearchAvailable()) {
            return;
        }

        try {
            dossierSearchRepository.deleteById(id);
        } catch (Exception e) {
            logger.warn("Failed to delete dossier index {}: {}", id, e.getMessage());
        }
    }
}
