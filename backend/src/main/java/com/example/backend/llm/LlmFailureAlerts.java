package com.example.backend.llm;

import com.example.backend.mandate.AgencyAlert;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Clé d'agence en échec durable (SF-29, EX-IAF-004) : Atlas ne reprend pas la main avec sa propre
 * clé, il prévient les administrateurs, une fois par jour au plus. Une nouvelle clé enregistrée
 * remet le compteur à zéro.
 */
@Component
public class LlmFailureAlerts {

    private static final Logger log = LoggerFactory.getLogger(LlmFailureAlerts.class);
    private static final Map<String, String> REASONS =
            Map.of(
                    "LLM_KEY_REFUSED", "Le fournisseur refuse la clé de l'agence.",
                    "LLM_MODEL_REFUSED", "Le fournisseur ne connaît plus le modèle choisi.",
                    "LLM_MODEL_UNSUITABLE",
                            "Le modèle choisi ne sait pas faire une partie de ce qu'Atlas demande.",
                    "LLM_BASE_URL_REFUSED",
                            "L'adresse du fournisseur mène maintenant à un réseau interdit.",
                    "LLM_CREDIT_EXHAUSTED",
                            "Le compte de l'agence n'a plus de crédit chez le fournisseur.");

    private final LlmProviderConfigRepository repository;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public LlmFailureAlerts(
            LlmProviderConfigRepository repository,
            ApplicationEventPublisher events,
            PlatformTransactionManager transactions) {
        this.repository = repository;
        this.events = events;
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** N'échoue jamais : l'appel au brain en cours ne doit pas en souffrir. */
    public void report(String orgId, String code) {
        String reason = REASONS.get(code);
        if (reason == null) {
            return;
        }
        if (orgId == null || LlmProviderConfig.PLATFORM_ORG.equals(orgId)) {
            log.warn("Fournisseur d'IA de la plateforme en échec : {}", code);
            return;
        }
        try {
            tx.executeWithoutResult(
                    s -> {
                        LocalDateTime now = LocalDateTime.now();
                        // Aucune ligne : c'est la clé de la plateforme, ou l'alerte est déjà partie.
                        if (repository.markAlerted(orgId, now, now.minusDays(1)) == 1) {
                            events.publishEvent(
                                    AgencyAlert.forRoles(
                                            orgId,
                                            Set.of("ADMIN"),
                                            "Fournisseur d'IA de l'agence à vérifier",
                                            reason
                                                    + " Des fonctions d'Atlas IA ne répondent plus tant"
                                                    + " que ce réglage n'est pas corrigé ou retiré.",
                                            "/pro/parametres/mcp?onglet=fournisseur"));
                        }
                    });
            log.warn("Fournisseur d'IA en échec pour {} : {}", orgId, code);
        } catch (RuntimeException e) {
            log.warn("Alerte fournisseur d'IA non envoyée pour {} : {}", orgId, e.getMessage());
        }
    }
}
