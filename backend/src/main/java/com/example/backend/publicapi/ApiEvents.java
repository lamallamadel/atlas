package com.example.backend.publicapi;

import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.event.DossierStatusChangedEvent;
import com.example.backend.service.WebhookService;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fait partir les événements de l'API publique (SF-20, lot 3.4). Un service ou un écouteur JPA
 * appelle {@link #emit}; après le commit, une livraison en attente est écrite pour chaque
 * abonnement actif de l'agence à cet événement, et {@code WebhookRetryWorker} l'envoie. Un
 * événement d'une transaction annulée ne part pas.
 */
@Component
public class ApiEvents {

    private static final Logger log = LoggerFactory.getLogger(ApiEvents.class);

    /** Pour les écouteurs JPA, que Spring ne construit pas. */
    private static volatile ApplicationEventPublisher publisher;

    private final WebhookService webhooks;
    private final TransactionTemplate newTransaction;

    public ApiEvents(
            ApplicationEventPublisher eventPublisher,
            WebhookService webhooks,
            PlatformTransactionManager transactions) {
        this.webhooks = webhooks;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        ApiEvents.publisher = eventPublisher;
    }

    /** Annonce un événement de l'agence ; sans agence ou hors de Spring (tests unitaires), rien. */
    public static void emit(String orgId, String type, Map<String, Object> data) {
        ApplicationEventPublisher p = publisher;
        if (p == null || orgId == null || orgId.isBlank()) {
            return;
        }
        p.publishEvent(new ApiEvent(orgId, type, data));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void enqueue(ApiEvent event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("event", event.type());
        payload.put("occurredAt", LocalDateTime.now().withNano(0).toString());
        payload.put("data", event.data());
        try {
            newTransaction.executeWithoutResult(
                    s -> webhooks.enqueue(event.orgId(), event.type(), payload));
        } catch (RuntimeException e) {
            log.warn("Événement {} non mis en file : {}", event.type(), e.getMessage());
        }
    }

    @EventListener
    public void onStatusChanged(DossierStatusChangedEvent e) {
        Dossier d = e.getDossier();
        if (d == null) {
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("dossierId", d.getId());
        data.put("fromStatus", e.getFromStatus() == null ? null : e.getFromStatus().name());
        data.put("toStatus", e.getToStatus() == null ? null : e.getToStatus().name());
        data.put("statusCode", d.getStatusCode());
        emit(d.getOrgId(), ApiEvent.DOSSIER_STATUS_CHANGED, data);
    }

    /** Contenu d'un événement de dossier : jamais le nom, le téléphone ou l'e-mail du contact. */
    public static Map<String, Object> dossier(Dossier d) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("dossierId", d.getId());
        data.put("status", d.getStatus() == null ? null : d.getStatus().name());
        data.put("statusCode", d.getStatusCode());
        data.put("caseType", d.getCaseType());
        data.put("source", d.getLeadSource());
        data.put("annonceId", d.getAnnonceId());
        return data;
    }

    /** Contenu d'un événement de rendez-vous. */
    public static Map<String, Object> appointment(AppointmentEntity a) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("appointmentId", a.getId());
        data.put("dossierId", a.getDossier() == null ? null : a.getDossier().getId());
        data.put("status", a.getStatus() == null ? null : a.getStatus().name());
        data.put("startTime", a.getStartTime() == null ? null : a.getStartTime().toString());
        data.put("endTime", a.getEndTime() == null ? null : a.getEndTime().toString());
        data.put("assignedTo", a.getAssignedTo());
        return data;
    }
}
