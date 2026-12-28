package com.example.backend.closing;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.PartiePrenanteEntity;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.PartiePrenanteRole;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.PartiePrenanteRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.service.OutboundMessageService;
import com.example.backend.util.TenantContext;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Rappels au client avant l'échéance d'une condition (7 jours, puis 2 jours avant) : WhatsApp quand
 * l'agence a configuré son numéro (modèle Meta {@value #TEMPLATE}, à faire approuver), sinon
 * e-mail. Toujours sous l'accord « suivi du dossier » du client ({@link
 * ConsentementType#TRANSACTIONNEL}) : sans accord, rien ne part et la condition le signale à
 * l'agent.
 */
@Service
public class ClosingReminderService {

    private static final Logger log = LoggerFactory.getLogger(ClosingReminderService.class);

    /** Modèle WhatsApp : {{1}} prénom, {{2}} condition, {{3}} échéance, {{4}} agence. */
    public static final String TEMPLATE = "closing_condition_reminder";

    static final List<Integer> DAYS_BEFORE = List.of(7, 2);
    static final String EMAIL_SUBJECT = "Rappel : une étape de votre vente approche";

    public static final String NO_CONTACT = "NO_CONTACT";
    public static final String NO_CONSENT = "NO_CONSENT";
    public static final String SEND_FAILED = "SEND_FAILED";

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);

    private final ClosingConditionRepository conditions;
    private final DossierRepository dossiers;
    private final PartiePrenanteRepository parties;
    private final OrganizationRepository organizations;
    private final WhatsAppProviderConfigRepository whatsAppConfigs;
    private final OutboundMessageService outbound;
    private final com.example.backend.branding.AgencyEmailLayout emailLayout;
    private final TransactionTemplate newTransaction;

    public ClosingReminderService(
            ClosingConditionRepository conditions,
            DossierRepository dossiers,
            PartiePrenanteRepository parties,
            OrganizationRepository organizations,
            WhatsAppProviderConfigRepository whatsAppConfigs,
            OutboundMessageService outbound,
            PlatformTransactionManager transactionManager,
            com.example.backend.branding.AgencyEmailLayout emailLayout) {
        this.conditions = conditions;
        this.dossiers = dossiers;
        this.parties = parties;
        this.organizations = organizations;
        this.whatsAppConfigs = whatsAppConfigs;
        this.outbound = outbound;
        this.emailLayout = emailLayout;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Scheduled(cron = "${atlas.closing.reminders-cron:0 30 9 * * *}")
    public void scheduled() {
        try {
            int sent = sendDue(LocalDate.now());
            if (sent > 0) {
                log.info("Rappels de conditions suspensives envoyés : {}", sent);
            }
        } catch (RuntimeException e) {
            log.warn("Rappels de conditions suspensives en échec : {}", e.getMessage(), e);
        }
    }

    /** Envoie les rappels du jour ; renvoie le nombre de messages mis en file. */
    public int sendDue(LocalDate today) {
        List<LocalDate> dues = DAYS_BEFORE.stream().map(today::plusDays).toList();
        int sent = 0;
        for (ClosingConditionEntity c :
                conditions.findByStatusAndRemindClientTrueAndDueDateIn(
                        ClosingConditionEntity.PENDING, dues)) {
            if (ClosingConditionEntity.AGENCY.equals(c.getParty())
                    || (c.getLastReminderAt() != null
                            && c.getLastReminderAt().toLocalDate().equals(today))) {
                continue;
            }
            String previous = TenantContext.getOrgId();
            TenantContext.setOrgId(c.getOrgId());
            try {
                Boolean ok = newTransaction.execute(status -> remind(c.getId(), today));
                if (Boolean.TRUE.equals(ok)) {
                    sent++;
                }
            } finally {
                if (previous != null) {
                    TenantContext.setOrgId(previous);
                } else {
                    TenantContext.clear();
                }
            }
        }
        return sent;
    }

    record Contact(String name, String phone, String email) {}

    boolean remind(Long conditionId, LocalDate today) {
        ClosingConditionEntity c = conditions.findById(conditionId).orElse(null);
        Dossier d = c == null ? null : dossiers.findById(c.getDossierId()).orElse(null);
        if (c == null
                || d == null
                || d.getStatus() == DossierStatus.WON
                || d.getStatus() == DossierStatus.LOST) {
            return false;
        }
        c.setLastReminderAt(LocalDateTime.now());
        Optional<Contact> contact = contact(d, c.getParty());
        if (contact.isEmpty()) {
            c.setReminderIssue(NO_CONTACT);
            return false;
        }
        String agency =
                organizations
                        .findByOrgId(d.getOrgId())
                        .map(o -> o.getDisplayName())
                        .orElse("Votre agence");
        String firstName = firstName(contact.get().name());
        String due = c.getDueDate().format(DATE);
        String text = message(firstName, c.getLabel(), due, agency);
        String key = "closing_" + c.getId() + "_" + c.getDueDate() + "_" + today;
        try {
            if (contact.get().phone() != null && whatsAppReady(d.getOrgId())) {
                Map<String, Object> payload = new HashMap<>();
                payload.put("language", "fr");
                payload.put(
                        "components",
                        List.of(
                                Map.of(
                                        "type",
                                        "body",
                                        "parameters",
                                        List.of(
                                                text(firstName),
                                                text(c.getLabel()),
                                                text(due),
                                                text(agency)))));
                payload.put("body", text);
                outbound.createOutboundMessage(
                        d.getId(),
                        MessageChannel.WHATSAPP,
                        contact.get().phone(),
                        TEMPLATE,
                        null,
                        payload,
                        key,
                        ConsentementType.TRANSACTIONNEL);
            } else if (contact.get().email() != null) {
                outbound.createOutboundMessage(
                        d.getId(),
                        MessageChannel.EMAIL,
                        contact.get().email(),
                        null,
                        EMAIL_SUBJECT,
                        emailLayout.payload(d.getOrgId(), text),
                        key,
                        ConsentementType.TRANSACTIONNEL);
            } else {
                c.setReminderIssue(NO_CONTACT);
                return false;
            }
        } catch (ResponseStatusException e) {
            c.setReminderIssue(NO_CONSENT);
            return false;
        } catch (RuntimeException e) {
            log.warn("Rappel de la condition {} non envoyé : {}", c.getId(), e.getMessage());
            c.setReminderIssue(SEND_FAILED);
            return false;
        }
        c.setReminderIssue(null);
        c.setReminderCount(c.getReminderCount() + 1);
        return true;
    }

    /**
     * Le client concerné : la partie inscrite au dossier avec ce rôle ; à défaut le contact du
     * dossier quand il est cette partie (acquéreur d'un dossier d'achat, vendeur d'un mandat).
     */
    Optional<Contact> contact(Dossier d, String party) {
        List<PartiePrenanteRole> roles =
                ClosingConditionEntity.BUYER.equals(party)
                        ? List.of(PartiePrenanteRole.BUYER)
                        : List.of(PartiePrenanteRole.SELLER, PartiePrenanteRole.OWNER);
        for (PartiePrenanteRole role : roles) {
            for (PartiePrenanteEntity p : parties.findByDossierId(d.getId())) {
                if (p.getRole() == role && (p.getPhone() != null || p.getEmail() != null)) {
                    return Optional.of(new Contact(name(p), p.getPhone(), p.getEmail()));
                }
            }
        }
        String caseType = d.getCaseType() == null ? "" : d.getCaseType();
        boolean leadIsParty =
                ClosingConditionEntity.BUYER.equals(party)
                        ? caseType.startsWith("CRM_LEAD_BUY")
                        : caseType.startsWith("CRM_MANDATE");
        if (leadIsParty && (d.getLeadPhone() != null || d.getLeadEmail() != null)) {
            return Optional.of(new Contact(d.getLeadName(), d.getLeadPhone(), d.getLeadEmail()));
        }
        return Optional.empty();
    }

    static String message(String firstName, String label, String due, String agency) {
        return "Bonjour "
                + firstName
                + ", rappel de "
                + agency
                + " : « "
                + label
                + " » est attendu pour le "
                + due
                + ". Si c'est déjà fait, répondez simplement à ce message.";
    }

    private static String name(PartiePrenanteEntity p) {
        if (p.getName() != null && !p.getName().isBlank()) {
            return p.getName();
        }
        return p.getFirstName();
    }

    private static String firstName(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        return name.trim().split("\\s+")[0];
    }

    private boolean whatsAppReady(String orgId) {
        return whatsAppConfigs
                .findByOrgId(orgId)
                .map(c -> Boolean.TRUE.equals(c.getEnabled()))
                .orElse(false);
    }

    private static Map<String, Object> text(String value) {
        return Map.of("type", "text", "text", value == null ? "" : value);
    }
}
