package com.example.backend.visits;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.EmailProviderConfigRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.service.NotificationService;
import com.example.backend.service.OutboundMessageService;
import com.example.backend.visits.VisitBookingService.VisitBookedEvent;
import com.example.backend.visits.VisitBookingService.VisitCancelledEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Après validation d'une visite réservée en ligne : confirmation au visiteur (WhatsApp, modèle
 * {@value #TEMPLATE}, sinon e-mail) avec son lien d'annulation, et notification à l'agent. Dans sa
 * propre transaction : un échec d'envoi ne remet jamais en cause la visite, il est noté sur la
 * réservation ({@code confirmation_issue}).
 */
@Service
public class VisitConfirmationService {

    private static final Logger log = LoggerFactory.getLogger(VisitConfirmationService.class);

    /** Modèle WhatsApp : {{1}} prénom, {{2}} bien, {{3}} date, {{4}} agence, {{5}} lien. */
    public static final String TEMPLATE = "visit_booking_confirmation";

    public static final String NO_CHANNEL = "NO_CHANNEL";
    public static final String NO_CONSENT = "NO_CONSENT";
    public static final String SEND_FAILED = "SEND_FAILED";

    private final VisitBookingRepository bookings;
    private final DossierRepository dossiers;
    private final AnnonceRepository annonces;
    private final OrganizationRepository organizations;
    private final WhatsAppProviderConfigRepository whatsAppConfigs;
    private final EmailProviderConfigRepository emailConfigs;
    private final OutboundMessageService outbound;
    private final com.example.backend.branding.AgencyEmailLayout emailLayout;
    private final NotificationService notifications;
    private final OrgScope orgScope;
    private final String publicBaseUrl;
    private final TransactionTemplate newTransaction;

    public VisitConfirmationService(
            VisitBookingRepository bookings,
            DossierRepository dossiers,
            AnnonceRepository annonces,
            OrganizationRepository organizations,
            WhatsAppProviderConfigRepository whatsAppConfigs,
            EmailProviderConfigRepository emailConfigs,
            OutboundMessageService outbound,
            NotificationService notifications,
            OrgScope orgScope,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl,
            PlatformTransactionManager transactionManager,
            com.example.backend.branding.AgencyEmailLayout emailLayout) {
        this.bookings = bookings;
        this.dossiers = dossiers;
        this.annonces = annonces;
        this.organizations = organizations;
        this.whatsAppConfigs = whatsAppConfigs;
        this.emailConfigs = emailConfigs;
        this.outbound = outbound;
        this.emailLayout = emailLayout;
        this.notifications = notifications;
        this.orgScope = orgScope;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onBooked(VisitBookedEvent event) {
        try {
            newTransaction.executeWithoutResult(
                    status -> orgScope.run(event.orgId(), () -> confirm(event.bookingId())));
        } catch (RuntimeException e) {
            log.warn(
                    "Visite {} : confirmation non envoyée : {}", event.bookingId(), e.getMessage());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onCancelled(VisitCancelledEvent event) {
        try {
            newTransaction.executeWithoutResult(
                    status ->
                            orgScope.run(event.orgId(), () -> notifyCancelled(event.bookingId())));
        } catch (RuntimeException e) {
            log.warn("Visite {} : agent non prévenu : {}", event.bookingId(), e.getMessage());
        }
    }

    /** Confirme la visite ; renvoie le problème rencontré, ou {@code null}. */
    String confirm(Long bookingId) {
        VisitBookingEntity b = bookings.findById(bookingId).orElse(null);
        if (b == null) {
            return null;
        }
        Dossier d = dossiers.findById(b.getDossierId()).orElse(null);
        if (d == null) {
            return null;
        }
        Annonce a = annonces.findById(b.getAnnonceId()).orElse(null);
        String title = a == null ? "votre visite" : a.getTitle();
        String place = a == null ? "" : VisitBookingService.location(a);
        String agency =
                organizations
                        .findByOrgId(b.getOrgId())
                        .map(o -> o.getDisplayName())
                        .orElse("l'agence");
        String lang = b.getLang();
        String firstName = VisitMessages.firstName(d.getLeadName());
        String when = VisitMessages.date(b.getStartTime(), lang);
        String link = publicBaseUrl + "/visite/" + b.getToken();
        String text = VisitMessages.confirmation(lang, firstName, title, when, place, agency, link);

        notifications.createInAppNotification(
                b.getOrgId(),
                d.getId(),
                b.getAgentId(),
                "Visite réservée en ligne",
                d.getLeadName()
                        + " visite « "
                        + title
                        + " » le "
                        + VisitMessages.dateFr(b.getStartTime())
                        + ".",
                "/pro/dossiers/" + d.getId());

        String issue = send(b, d, lang, firstName, title, when, agency, link, text);
        b.setConfirmationIssue(issue);
        bookings.save(b);
        return issue;
    }

    private String send(
            VisitBookingEntity b,
            Dossier d,
            String lang,
            String firstName,
            String title,
            String when,
            String agency,
            String link,
            String text) {
        String key = "visit_booking_" + b.getId();
        try {
            if (b.getPhone() != null && whatsAppReady(b.getOrgId())) {
                Map<String, Object> payload = new HashMap<>();
                payload.put("language", lang);
                payload.put(
                        "components",
                        List.of(
                                Map.of(
                                        "type",
                                        "body",
                                        "parameters",
                                        List.of(
                                                param(firstName),
                                                param(title),
                                                param(when),
                                                param(agency),
                                                param(link)))));
                payload.put("body", text);
                outbound.createOutboundMessage(
                        d.getId(),
                        MessageChannel.WHATSAPP,
                        b.getPhone(),
                        TEMPLATE,
                        null,
                        payload,
                        key,
                        ConsentementType.TRANSACTIONNEL);
            } else if (d.getLeadEmail() != null) {
                outbound.createOutboundMessage(
                        d.getId(),
                        MessageChannel.EMAIL,
                        d.getLeadEmail(),
                        null,
                        VisitMessages.subject(lang),
                        emailLayout.payload(b.getOrgId(), text),
                        key,
                        ConsentementType.TRANSACTIONNEL);
            } else {
                return NO_CHANNEL;
            }
        } catch (ResponseStatusException e) {
            return NO_CONSENT;
        } catch (RuntimeException e) {
            log.warn("Visite {} : confirmation en échec : {}", b.getId(), e.getMessage());
            return SEND_FAILED;
        }
        return null;
    }

    void notifyCancelled(Long bookingId) {
        bookings.findById(bookingId)
                .ifPresent(
                        b -> {
                            Dossier d = dossiers.findById(b.getDossierId()).orElse(null);
                            String who = d == null ? "Le visiteur" : d.getLeadName();
                            notifications.createInAppNotification(
                                    b.getOrgId(),
                                    b.getDossierId(),
                                    b.getAgentId(),
                                    "Visite annulée",
                                    who
                                            + " a annulé sa visite du "
                                            + VisitMessages.dateFr(b.getStartTime())
                                            + ". Le créneau est de nouveau libre.",
                                    "/pro/dossiers/" + b.getDossierId());
                        });
    }

    /** L'agence peut envoyer la confirmation à ce visiteur : sinon, ne rien lui promettre. */
    boolean canConfirm(VisitBookingEntity b, String email) {
        if (b.getPhone() != null && whatsAppReady(b.getOrgId())) {
            return true;
        }
        return email != null
                && emailConfigs
                        .findByOrgId(b.getOrgId())
                        .map(c -> Boolean.TRUE.equals(c.getEnabled()))
                        .orElse(false);
    }

    private boolean whatsAppReady(String orgId) {
        return whatsAppConfigs
                .findByOrgId(orgId)
                .map(c -> Boolean.TRUE.equals(c.getEnabled()))
                .orElse(false);
    }

    private static Map<String, Object> param(String value) {
        return Map.of("type", "text", "text", value);
    }
}
