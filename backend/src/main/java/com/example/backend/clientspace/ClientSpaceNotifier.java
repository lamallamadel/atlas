package com.example.backend.clientspace;

import com.example.backend.branding.AgencyEmailLayout;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.service.NotificationService;
import com.example.backend.service.OutboundMessageService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Messages de l'espace client : au client (WhatsApp si l'agence a configuré son numéro, sinon
 * e-mail ; toujours avec l'accord « suivi du dossier »), et à l'agent du dossier (notification).
 * Appelé avec l'organisation du dossier dans {@code TenantContext}.
 */
@Component
public class ClientSpaceNotifier {

    private static final Logger log = LoggerFactory.getLogger(ClientSpaceNotifier.class);

    /** Modèle Meta d'invitation (à faire approuver) : prénom, agence, lien. */
    public static final String TEMPLATE_INVITE = "client_space_invite";

    /** Modèle Meta de nouvelle (à faire approuver) : prénom, agence, texte, lien. */
    public static final String TEMPLATE_UPDATE = "client_space_update";

    public static final String WHATSAPP = "WHATSAPP";
    public static final String EMAIL = "EMAIL";

    private final OutboundMessageService outbound;
    private final WhatsAppProviderConfigRepository whatsAppConfigs;
    private final OrganizationRepository organizations;
    private final AgencyEmailLayout emailLayout;
    private final NotificationService notifications;
    private final ApplicationEventPublisher events;
    private final ConsentementRepository consents;

    public ClientSpaceNotifier(
            OutboundMessageService outbound,
            WhatsAppProviderConfigRepository whatsAppConfigs,
            OrganizationRepository organizations,
            AgencyEmailLayout emailLayout,
            NotificationService notifications,
            ApplicationEventPublisher events,
            ConsentementRepository consents) {
        this.outbound = outbound;
        this.whatsAppConfigs = whatsAppConfigs;
        this.organizations = organizations;
        this.emailLayout = emailLayout;
        this.notifications = notifications;
        this.events = events;
        this.consents = consents;
    }

    /**
     * Accord « suivi du dossier » donné sur ce canal (dernier enregistrement). Vérifié avant
     * l'envoi : un refus du service d'envoi marquerait la transaction de la requête comme à
     * annuler.
     */
    boolean agreed(Long dossierId, ConsentementChannel channel) {
        return consents
                .findByDossierIdAndChannelAndConsentTypeOrderByUpdatedAtDesc(
                        dossierId, channel, ConsentementType.TRANSACTIONNEL)
                .stream()
                .findFirst()
                .map(c -> c.getStatus() == ConsentementStatus.GRANTED)
                .orElse(false);
    }

    public boolean whatsAppReady(String orgId) {
        return whatsAppConfigs
                .findByOrgId(orgId)
                .map(c -> Boolean.TRUE.equals(c.getEnabled()))
                .orElse(false);
    }

    public String agencyName(String orgId) {
        return organizations
                .findByOrgId(orgId)
                .map(o -> o.getDisplayName())
                .filter(n -> n != null && !n.isBlank())
                .orElse("Votre agence");
    }

    static String firstName(Dossier d) {
        String name = d.getLeadName();
        if (name == null || name.isBlank()) {
            return "";
        }
        return name.trim().split("\\s+")[0];
    }

    /** Invitation choisie par l'agent : l'échec (pas de numéro, pas d'accord) remonte en 4xx. */
    public void invite(Dossier d, String channel, String url, String until) {
        String agency = agencyName(d.getOrgId());
        String first = firstName(d);
        String text =
                "Bonjour"
                        + (first.isEmpty() ? "" : " " + first)
                        + ",\n\n"
                        + agency
                        + " vous ouvre un espace pour suivre votre dossier : où il en est, vos"
                        + " rendez-vous, les documents partagés, et pour écrire à votre"
                        + " conseiller.\n\n"
                        + url
                        + "\n\nCe lien est personnel : ne le transférez pas. Il reste valable"
                        + " jusqu'au "
                        + until
                        + ".";
        String key = "client_space_invite_" + d.getId() + "_" + url.hashCode();
        ConsentementChannel consentChannel =
                WHATSAPP.equals(channel) ? ConsentementChannel.WHATSAPP : ConsentementChannel.EMAIL;
        boolean hasContact =
                WHATSAPP.equals(channel)
                        ? d.getLeadPhone() != null && !d.getLeadPhone().isBlank()
                        : d.getLeadEmail() != null && !d.getLeadEmail().isBlank();
        boolean ready = !WHATSAPP.equals(channel) || whatsAppReady(d.getOrgId());
        if (hasContact && ready && !agreed(d.getId(), consentChannel)) {
            throw noConsent(channel);
        }
        try {
            if (WHATSAPP.equals(channel)) {
                if (d.getLeadPhone() == null || d.getLeadPhone().isBlank()) {
                    throw bad("Le dossier n'a pas de numéro de téléphone.");
                }
                if (!whatsAppReady(d.getOrgId())) {
                    throw bad(
                            "WhatsApp n'est pas configuré pour l'agence : envoyez le lien par"
                                    + " e-mail ou copiez-le.");
                }
                outbound.createOutboundMessage(
                        d.getId(),
                        MessageChannel.WHATSAPP,
                        d.getLeadPhone(),
                        TEMPLATE_INVITE,
                        null,
                        whatsapp(text, List.of(first, agency, url)),
                        key,
                        ConsentementType.TRANSACTIONNEL);
            } else {
                if (d.getLeadEmail() == null || d.getLeadEmail().isBlank()) {
                    throw bad("Le dossier n'a pas d'adresse e-mail.");
                }
                outbound.createOutboundMessage(
                        d.getId(),
                        MessageChannel.EMAIL,
                        d.getLeadEmail(),
                        null,
                        "Votre espace client — " + agency,
                        emailLayout.payload(d.getOrgId(), text),
                        key,
                        ConsentementType.TRANSACTIONNEL);
            }
        } catch (ResponseStatusException e) {
            if (e.getStatusCode().value() == HttpStatus.UNPROCESSABLE_ENTITY.value()) {
                throw noConsent(channel);
            }
            throw e;
        }
    }

    /**
     * Prévient le client d'une nouveauté dans son espace (réponse, rendez-vous, avis demandé). Sans
     * canal ni accord, on n'insiste pas : le client la verra à sa prochaine visite.
     */
    public boolean update(Dossier d, String news, String url, String key) {
        String agency = agencyName(d.getOrgId());
        String first = firstName(d);
        String text =
                "Bonjour"
                        + (first.isEmpty() ? "" : " " + first)
                        + ",\n\n"
                        + news
                        + "\n\nVotre espace client : "
                        + url
                        + "\n\n"
                        + agency;
        try {
            if (d.getLeadPhone() != null
                    && !d.getLeadPhone().isBlank()
                    && whatsAppReady(d.getOrgId())
                    && agreed(d.getId(), ConsentementChannel.WHATSAPP)) {
                outbound.createOutboundMessage(
                        d.getId(),
                        MessageChannel.WHATSAPP,
                        d.getLeadPhone(),
                        TEMPLATE_UPDATE,
                        null,
                        whatsapp(text, List.of(first, agency, news, url)),
                        key,
                        ConsentementType.TRANSACTIONNEL);
                return true;
            }
            if (d.getLeadEmail() != null
                    && !d.getLeadEmail().isBlank()
                    && agreed(d.getId(), ConsentementChannel.EMAIL)) {
                outbound.createOutboundMessage(
                        d.getId(),
                        MessageChannel.EMAIL,
                        d.getLeadEmail(),
                        null,
                        "Du nouveau dans votre espace client — " + agency,
                        emailLayout.payload(d.getOrgId(), text),
                        key,
                        ConsentementType.TRANSACTIONNEL);
                return true;
            }
        } catch (RuntimeException e) {
            log.info(
                    "Nouvelle de l'espace client du dossier {} non envoyée : {}",
                    d.getId(),
                    e.getMessage());
        }
        return false;
    }

    /** Notification à l'agent du dossier ; sans agent, aux responsables de l'agence. */
    public void agent(Dossier d, String subject, String message) {
        String path = "/pro/dossiers/" + d.getId() + "?onglet=espace-client";
        String recipient = d.getAssignedTo() != null ? d.getAssignedTo() : d.getCreatedBy();
        try {
            if (recipient != null && !recipient.isBlank()) {
                notifications.createInAppNotification(
                        d.getOrgId(), d.getId(), recipient, subject, message, path);
            } else {
                events.publishEvent(AgencyAlert.of(d.getOrgId(), subject, message, path));
            }
        } catch (RuntimeException e) {
            log.warn("Notification de l'espace client non créée : {}", e.getMessage());
        }
    }

    private static Map<String, Object> whatsapp(String text, List<String> params) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("language", "fr");
        payload.put(
                "components",
                List.of(
                        Map.of(
                                "type",
                                "body",
                                "parameters",
                                params.stream()
                                        .map(
                                                p ->
                                                        Map.of(
                                                                "type",
                                                                "text",
                                                                "text",
                                                                p == null ? "" : p))
                                        .toList())));
        payload.put("body", text);
        return payload;
    }

    private static ResponseStatusException noConsent(String channel) {
        return new ResponseStatusException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "Le client n'a pas donné son accord pour être contacté par "
                        + (WHATSAPP.equals(channel) ? "WhatsApp" : "e-mail")
                        + " au sujet de son dossier. Demandez-le depuis l'onglet"
                        + " Consentements, ou copiez le lien.");
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
