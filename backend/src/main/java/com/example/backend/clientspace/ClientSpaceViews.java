package com.example.backend.clientspace;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Réponses de l'espace client (côté client) et de son onglet sur le dossier (côté agence). */
public final class ClientSpaceViews {

    private ClientSpaceViews() {}

    // ------------------------------------------------------------------ côté client

    public record Agency(
            String name,
            String logoUrl,
            String phone,
            String email,
            String website,
            String pageUrl) {}

    public record Agent(String name, String phone, String email) {}

    /** {@code state} : DONE, CURRENT ou TODO. */
    public record Step(String label, String state) {}

    /** {@code stage} : OPEN, WON ou LOST. */
    public record Progress(String kind, String headline, String stage, List<Step> steps) {}

    public record Listing(
            Long id,
            String title,
            String city,
            BigDecimal price,
            String currency,
            Double surface,
            String type,
            String photo,
            boolean published) {}

    public record Appointment(
            Long id, LocalDateTime start, LocalDateTime end, String location, String status) {}

    public record Update(LocalDateTime at, String text) {}

    public record Document(Long id, String name, String contentType, Long size, LocalDateTime at) {}

    /** {@code author} : CLIENT ou AGENT. */
    public record Message(Long id, String author, String body, LocalDateTime at) {}

    public record AppointmentRequest(
            Long id,
            LocalDateTime start,
            LocalDateTime end,
            String notes,
            String status,
            String agentResponse,
            Long appointmentId,
            LocalDateTime createdAt) {}

    /** {@code interest} : INTERESTED, NOT_INTERESTED ou null. */
    public record Recommendation(
            Listing listing, Integer score, List<String> reasons, String interest) {}

    public record Survey(Long id, String title, LocalDateTime createdAt) {}

    /** Accord par canal (WHATSAPP, EMAIL, SMS) et par usage (TRANSACTIONNEL, MARKETING). */
    public record Consent(String channel, String type, boolean granted) {}

    /** Dossier que le lien ouvre aussi. {@code stage} : OPEN, WON ou LOST. */
    public record OtherDossier(
            Long id, String kind, String stage, LocalDateTime createdAt, boolean current) {}

    /** {@code kind} : SALE, PURCHASE, MANAGEMENT, TENANCY. */
    public record ClientAccount(
            Long id, String kind, String status, LocalDateTime openedAt, LocalDateTime closedAt) {}

    /**
     * @param coHolder lien d'un cotitulaire : suivi et documents seulement, en lecture
     */
    public record ClientView(
            String firstName,
            Agency agency,
            Agent agent,
            Progress progress,
            Listing listing,
            List<Appointment> appointments,
            List<Update> updates,
            List<Document> documents,
            List<Message> messages,
            List<AppointmentRequest> requests,
            List<Recommendation> recommendations,
            List<Survey> surveys,
            List<Consent> consents,
            LocalDateTime linkExpiresAt,
            List<OtherDossier> dossiers,
            List<ClientAccount> accounts,
            boolean coHolder) {}

    // ------------------------------------------------------------------ côté agence

    public record LinkStatus(
            boolean active,
            String url,
            String channel,
            LocalDateTime sentAt,
            String sentBy,
            LocalDateTime expiresAt,
            LocalDateTime lastUsedAt,
            boolean hasPhone,
            boolean hasEmail,
            boolean whatsAppReady) {}

    public record SurveyResult(
            Long id,
            String title,
            LocalDateTime createdAt,
            LocalDateTime completedAt,
            Integer overall,
            Integer communication,
            Integer responsiveness,
            Integer professionalism,
            String comments) {}

    /** Cotitulaire du dossier ; {@code url} vide tant qu'il n'a pas de lien. */
    public record CoHolder(
            Long contactId,
            String name,
            String url,
            LocalDateTime expiresAt,
            LocalDateTime lastUsedAt) {}

    public record ProView(
            LinkStatus link,
            List<Message> messages,
            long unread,
            List<AppointmentRequest> requests,
            List<SurveyResult> surveys,
            long sharedDocuments,
            List<CoHolder> coHolders) {}
}
