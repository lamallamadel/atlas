package com.example.backend.service;

import com.example.backend.dto.MessageCreateRequest;
import com.example.backend.dto.MessageResponse;
import com.example.backend.dto.WhatsAppReplyResponse;
import com.example.backend.dto.WhatsAppTemplateOption;
import com.example.backend.dto.WhatsAppTemplateSendRequest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OutboundMessageEntity;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.entity.enums.TemplateCategory;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.repository.AnnonceDossierMatchRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.repository.WhatsAppTemplateRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.visits.VisitBookingEntity;
import com.example.backend.visits.VisitBookingRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Modèles WhatsApp que l'agent envoie depuis le dossier : relance, proposition d'un bien, avis
 * après une visite. Contrairement au message libre, un modèle approuvé par Meta part aussi hors de
 * la fenêtre de 24 h.
 *
 * <p>Le texte montré est celui du modèle de l'agence (celui que Meta a approuvé), complété par les
 * données du dossier : l'agent ne le modifie pas. Relance et proposition sont de la prospection
 * (accord MARKETING confirmé par le client) ; l'avis relève du suivi (TRANSACTIONNEL).
 */
@Service
public class DossierWhatsAppTemplateService {

    static final List<String> NAMES =
            List.of(
                    WhatsAppTemplateCatalog.FOLLOW_UP,
                    WhatsAppTemplateCatalog.PROPERTY,
                    WhatsAppTemplateCatalog.VISIT_FEEDBACK);

    private static final Pattern VARIABLE = Pattern.compile("\\{\\{(\\d+)}}");
    private static final Locale ARABIC = Locale.forLanguageTag("ar-MA");

    private final DossierRepository dossiers;
    private final AnnonceRepository annonces;
    private final AnnonceDossierMatchRepository matches;
    private final AppointmentRepository appointments;
    private final VisitBookingRepository bookings;
    private final ConsentementRepository consents;
    private final OrganizationRepository organizations;
    private final WhatsAppProviderConfigRepository configs;
    private final WhatsAppTemplateRepository templates;
    private final OutboundMessageRepository outboundMessages;
    private final OutboundMessageService outbound;
    private final MessageService messages;
    private final ActivityService activities;
    private final String publicBaseUrl;

    public DossierWhatsAppTemplateService(
            DossierRepository dossiers,
            AnnonceRepository annonces,
            AnnonceDossierMatchRepository matches,
            AppointmentRepository appointments,
            VisitBookingRepository bookings,
            ConsentementRepository consents,
            OrganizationRepository organizations,
            WhatsAppProviderConfigRepository configs,
            WhatsAppTemplateRepository templates,
            OutboundMessageRepository outboundMessages,
            OutboundMessageService outbound,
            MessageService messages,
            ActivityService activities,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl) {
        this.dossiers = dossiers;
        this.annonces = annonces;
        this.matches = matches;
        this.appointments = appointments;
        this.bookings = bookings;
        this.consents = consents;
        this.organizations = organizations;
        this.configs = configs;
        this.templates = templates;
        this.outboundMessages = outboundMessages;
        this.outbound = outbound;
        this.messages = messages;
        this.activities = activities;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** Ce que l'agent peut envoyer, texte complété et raisons d'un blocage. N'envoie rien. */
    @Transactional(readOnly = true)
    public List<WhatsAppTemplateOption> options(Long dossierId, Long annonceId) {
        Dossier dossier = requireDossier(dossierId);
        return WhatsAppTemplateCatalog.ENTRIES.stream()
                .filter(e -> NAMES.contains(e.name()))
                .filter(
                        e ->
                                annonceId != null
                                        || !WhatsAppTemplateCatalog.PROPERTY.equals(e.name()))
                .map(e -> prepare(dossier, e, annonceId))
                .map(
                        p ->
                                new WhatsAppTemplateOption(
                                        p.entry().name(),
                                        p.entry().language(),
                                        p.text(),
                                        p.blockers()))
                .toList();
    }

    @Transactional
    public WhatsAppReplyResponse send(Long dossierId, WhatsAppTemplateSendRequest request) {
        Dossier dossier = requireDossier(dossierId);
        WhatsAppTemplateCatalog.Entry entry =
                WhatsAppTemplateCatalog.ENTRIES.stream()
                        .filter(e -> request != null && e.name().equals(request.name()))
                        .filter(e -> NAMES.contains(e.name()))
                        .filter(e -> e.language().equals(request.language()))
                        .findFirst()
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.BAD_REQUEST,
                                                "Ce modèle ou cette langue n'existe pas."));
        Prepared p = prepare(dossier, entry, request.annonceId());
        if (!p.blockers().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, p.blockers().get(0));
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("language", entry.language());
        payload.put(
                "components",
                List.of(
                        Map.of(
                                "type",
                                "body",
                                "parameters",
                                p.values().stream()
                                        .map(v -> Map.of("type", "text", "text", v))
                                        .toList())));
        payload.put("body", p.text());
        payload.put("kind", "AGENT_TEMPLATE");
        if (p.match() != null) {
            payload.put("annonceId", p.match().getAnnonceId());
            payload.put("matchId", p.match().getId());
        }
        OutboundMessageEntity sent =
                outbound.createOutboundMessage(
                        dossierId,
                        MessageChannel.WHATSAPP,
                        dossier.getLeadPhone(),
                        entry.name(),
                        null,
                        payload,
                        p.key(),
                        p.consent());

        LocalDateTime now = LocalDateTime.now();
        if (p.match() != null) {
            markPitched(p.match(), sent.getId(), now);
        }

        MessageCreateRequest thread = new MessageCreateRequest();
        thread.setDossierId(dossierId);
        thread.setChannel(MessageChannel.WHATSAPP);
        thread.setDirection(MessageDirection.OUTBOUND);
        thread.setContent(p.text());
        thread.setTimestamp(now);
        MessageResponse saved = messages.create(thread);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("outboundMessageId", sent.getId());
        meta.put("channel", MessageChannel.WHATSAPP.name());
        meta.put("template", entry.name());
        activities.logActivity(
                dossierId, ActivityType.MESSAGE_SENT, activityText(entry.name(), p), meta);

        return new WhatsAppReplyResponse(sent.getId(), saved.getId(), sent.getStatus().name());
    }

    // ---------- préparation ----------

    /**
     * @param match suivi du bien concerné, mis à jour à l'envoi (null sans bien)
     * @param key clé anti-doublon du message
     */
    private record Prepared(
            WhatsAppTemplateCatalog.Entry entry,
            List<String> values,
            String text,
            AnnonceDossierMatch match,
            String subject,
            ConsentementType consent,
            String key,
            List<String> blockers) {}

    /** Données du dossier dans l'ordre des variables ; {@code missing} dit ce qui manque. */
    private record Content(
            List<String> values,
            AnnonceDossierMatch match,
            String subject,
            String key,
            String missing) {}

    private Prepared prepare(Dossier dossier, WhatsAppTemplateCatalog.Entry entry, Long annonceId) {
        Content content =
                switch (entry.name()) {
                    case WhatsAppTemplateCatalog.FOLLOW_UP ->
                            followUp(dossier, entry.language(), annonceId);
                    case WhatsAppTemplateCatalog.PROPERTY ->
                            property(dossier, entry.language(), annonceId);
                    default -> visitFeedback(dossier, entry.language());
                };
        List<String> values = content.values().stream().map(this::parameter).toList();

        Optional<WhatsAppTemplate> template =
                templates.findByNameAndLanguage(entry.name(), entry.language());
        String approvedText = template.map(DossierWhatsAppTemplateService::body).orElse(null);
        // L'administrateur a pu retoucher le brouillon : c'est son texte qui part.
        String text = approvedText != null ? approvedText : entry.text();

        ConsentementType consent =
                entry.category() == TemplateCategory.MARKETING
                                || template.map(WhatsAppTemplate::getCategory).orElse(null)
                                        == TemplateCategory.MARKETING
                        ? ConsentementType.MARKETING
                        : ConsentementType.TRANSACTIONNEL;

        List<String> blockers = new ArrayList<>();
        if (dossier.getLeadPhone() == null || dossier.getLeadPhone().isBlank()) {
            blockers.add("Ce dossier n'a pas de numéro de téléphone.");
        }
        if (content.missing() != null) {
            blockers.add(content.missing());
        }
        if (!configs.findByOrgId(dossier.getOrgId())
                .map(WhatsAppProviderConfig::getEnabled)
                .orElse(false)) {
            blockers.add("Le WhatsApp de l'agence n'est pas connecté.");
        }
        if (template.isEmpty() || !usable(template.get().getStatus())) {
            blockers.add(
                    "Ce modèle n'est pas encore approuvé par Meta. L'administrateur le prépare dans"
                            + " Paramètres, Intégrations.");
        } else if (approvedText == null || !sameVariables(entry.text(), approvedText)) {
            blockers.add(
                    "Les variables de ce modèle ont été modifiées : Atlas ne peut plus le"
                        + " remplir.");
        }
        String refusal = consentProblem(dossier.getId(), consent);
        if (refusal != null) {
            blockers.add(refusal);
        }
        if (content.key() != null
                && outboundMessages
                        .findByOrgIdAndIdempotencyKey(dossier.getOrgId(), content.key())
                        .isPresent()) {
            blockers.add(
                    WhatsAppTemplateCatalog.VISIT_FEEDBACK.equals(entry.name())
                            ? "Son avis sur cette visite a déjà été demandé."
                            : "Ce message lui a déjà été envoyé aujourd'hui.");
        }
        return new Prepared(
                entry,
                values,
                content.missing() == null ? fill(text, values) : null,
                content.match(),
                content.subject(),
                consent,
                content.key(),
                blockers);
    }

    private Content followUp(Dossier d, String lang, Long annonceId) {
        boolean ar = "ar".equals(lang);
        AnnonceDossierMatch match = annonceId == null ? null : match(d, annonceId);
        Long subjectId = match != null ? match.getAnnonceId() : d.getAnnonceId();
        String title = subjectId == null ? null : title(annonce(d, subjectId));
        String subject = title != null ? title : ar ? "مشروعكم العقاري" : "votre projet immobilier";
        String agent =
                d.getAssignedToName() != null && !d.getAssignedToName().isBlank()
                        ? d.getAssignedToName()
                        : ar ? "مستشاركم" : "votre conseiller";
        return new Content(
                List.of(firstName(d, ar), subject, agent, agency(d, ar)),
                match,
                title,
                "tpl-follow-up-" + d.getId() + "-" + LocalDate.now(),
                null);
    }

    private Content property(Dossier d, String lang, Long annonceId) {
        boolean ar = "ar".equals(lang);
        AnnonceDossierMatch match = annonceId == null ? null : match(d, annonceId);
        if (match == null) {
            return missing("Choisissez d'abord un bien pour ce client.");
        }
        if (AnnonceDossierMatch.STATUS_DISMISSED.equals(match.getStatus())) {
            return missing(PropertyPitchService.BLOCKER_DISMISSED);
        }
        Annonce a = annonce(d, annonceId);
        // Le message donne le lien public : il doit s'ouvrir.
        if (a == null
                || AnnonceStatus.normalize(a.getStatus()) != AnnonceStatus.PUBLISHED
                || a.getPlatformHeldAt() != null) {
            return missing("Ce bien n'est pas publié : le lien du message ne s'ouvrirait pas.");
        }
        if (title(a) == null
                || a.getPrice() == null
                || a.getCity() == null
                || a.getCity().isBlank()) {
            return missing("Il manque le titre, le prix ou la ville de ce bien.");
        }
        return new Content(
                List.of(
                        firstName(d, ar),
                        title(a),
                        a.getCity(),
                        price(a, ar),
                        publicBaseUrl + "/annonces/" + a.getId()),
                match,
                title(a),
                "tpl-property-" + d.getId() + "-" + a.getId() + "-" + LocalDate.now(),
                null);
    }

    /**
     * Dernière visite passée dont on connaît le bien (réservée en ligne ou planifiée par Atlas).
     */
    private Content visitFeedback(Dossier d, String lang) {
        boolean ar = "ar".equals(lang);
        LocalDateTime now = LocalDateTime.now();
        List<AppointmentEntity> past =
                appointments.findByDossier_Id(d.getId()).stream()
                        .filter(a -> a.getEndTime() != null && a.getEndTime().isBefore(now))
                        .filter(
                                a ->
                                        !AppointmentStatus.NOT_HELD.contains(a.getStatus())
                                                && a.getStatus() != AppointmentStatus.RESCHEDULED)
                        .sorted(Comparator.comparing(AppointmentEntity::getStartTime).reversed())
                        .toList();
        List<AnnonceDossierMatch> links =
                matches.findByOrgIdAndDossierIdOrderByScoreDescIdAsc(d.getOrgId(), d.getId());
        for (AppointmentEntity visit : past) {
            Long annonceId =
                    bookings.findByAppointmentId(visit.getId())
                            .map(VisitBookingEntity::getAnnonceId)
                            .orElseGet(
                                    () ->
                                            links.stream()
                                                    .filter(
                                                            m ->
                                                                    visit.getId()
                                                                            .equals(
                                                                                    m
                                                                                            .getVisitAppointmentId()))
                                                    .map(AnnonceDossierMatch::getAnnonceId)
                                                    .findFirst()
                                                    .orElse(null));
            String title = annonceId == null ? null : title(annonce(d, annonceId));
            if (title != null) {
                String day =
                        visit.getStartTime()
                                .format(
                                        DateTimeFormatter.ofPattern(
                                                "EEEE d MMMM", ar ? ARABIC : Locale.FRENCH));
                return new Content(
                        List.of(firstName(d, ar), title, day, agency(d, ar)),
                        null,
                        title,
                        "tpl-visit-feedback-" + visit.getId(),
                        null);
            }
        }
        return missing("Aucune visite passée d'un bien dans ce dossier.");
    }

    private static Content missing(String reason) {
        return new Content(List.of(), null, null, null, reason);
    }

    // ---------- vérifications ----------

    private static boolean usable(TemplateStatus status) {
        return status == TemplateStatus.APPROVED || status == TemplateStatus.ACTIVE;
    }

    private static boolean sameVariables(String expected, String actual) {
        return variables(expected).equals(variables(actual));
    }

    private static List<String> variables(String text) {
        return VARIABLE.matcher(text).results().map(r -> r.group(1)).distinct().sorted().toList();
    }

    private String consentProblem(Long dossierId, ConsentementType type) {
        List<ConsentementEntity> found =
                consents.findByDossierIdAndChannelAndConsentTypeOrderByUpdatedAtDesc(
                        dossierId, ConsentementChannel.WHATSAPP, type);
        ConsentementEntity latest = found.isEmpty() ? null : found.get(0);
        boolean granted =
                latest != null
                        && latest.getStatus() == ConsentementStatus.GRANTED
                        && (latest.getExpiresAt() == null
                                || latest.getExpiresAt().isAfter(LocalDateTime.now()));
        if (type == ConsentementType.MARKETING) {
            return granted && PropertyPitchService.clientConfirmed(latest)
                    ? null
                    : "Le client n'a pas confirmé son accord pour recevoir des propositions par"
                            + " WhatsApp. Envoyez-lui le lien depuis l'onglet Client et accords.";
        }
        return granted
                ? null
                : "Le client n'a pas donné son accord pour le suivi de son dossier par WhatsApp."
                        + " Notez-le dans l'onglet Client et accords.";
    }

    // ---------- données ----------

    private Dossier requireDossier(Long dossierId) {
        String orgId = TenantContext.getOrgId();
        return dossiers.findById(dossierId)
                .filter(d -> orgId != null && orgId.equals(d.getOrgId()))
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Dossier introuvable."));
    }

    private AnnonceDossierMatch match(Dossier d, Long annonceId) {
        return matches.findByOrgIdAndDossierIdAndAnnonceId(d.getOrgId(), d.getId(), annonceId)
                .orElse(null);
    }

    private Annonce annonce(Dossier d, Long annonceId) {
        return annonces.findById(annonceId)
                .filter(a -> d.getOrgId().equals(a.getOrgId()))
                .orElse(null);
    }

    private String agency(Dossier d, boolean ar) {
        return organizations
                .findByOrgId(d.getOrgId())
                .map(o -> o.getDisplayName())
                .filter(n -> !n.isBlank())
                .orElse(ar ? "الوكالة" : "l'agence");
    }

    private static String title(Annonce a) {
        return a == null || a.getTitle() == null || a.getTitle().isBlank() ? null : a.getTitle();
    }

    private static String firstName(Dossier d, boolean ar) {
        String first = PropertyPitchService.firstName(d.getLeadName());
        return first != null ? first : ar ? "سيدتي، سيدي" : "Madame, Monsieur";
    }

    private static String price(Annonce a, boolean ar) {
        String amount = String.format(Locale.FRANCE, "%,.0f", a.getPrice()).replaceAll("\\h", " ");
        String currency = a.getCurrency() == null ? "MAD" : a.getCurrency();
        boolean monthly =
                a.getType() == AnnonceType.RENT
                        || a.getType() == AnnonceType.RENTAL
                        || a.getType() == AnnonceType.LEASE;
        if (ar) {
            return amount
                    + " "
                    + ("MAD".equals(currency) ? "درهم" : currency)
                    + (monthly ? " شهريا" : "");
        }
        return amount + " " + currency + (monthly ? " par mois" : "");
    }

    /** Meta refuse un paramètre avec un saut de ligne, une tabulation ou plusieurs espaces. */
    private String parameter(String value) {
        return value.replaceAll("[\\s\\h]+", " ").strip();
    }

    private static String body(WhatsAppTemplate t) {
        if (t.getComponents() == null) {
            return null;
        }
        return t.getComponents().stream()
                .filter(c -> "BODY".equalsIgnoreCase(String.valueOf(c.get("type"))))
                .map(c -> c.get("text"))
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .findFirst()
                .orElse(null);
    }

    private static String fill(String text, List<String> values) {
        return VARIABLE.matcher(text)
                .replaceAll(
                        r -> {
                            int i = Integer.parseInt(r.group(1)) - 1;
                            return Matcher.quoteReplacement(
                                    i >= 0 && i < values.size() ? values.get(i) : r.group());
                        });
    }

    private void markPitched(AnnonceDossierMatch m, Long messageId, LocalDateTime now) {
        m.setPitchedAt(now);
        m.setPitchChannel(MessageChannel.WHATSAPP.name());
        m.setPitchMessageId(messageId);
        m.closeFollowUp(now);
        if (AnnonceDossierMatch.STATUS_NEW.equals(m.getStatus())) {
            m.setStatus(AnnonceDossierMatch.STATUS_SEEN);
        }
        matches.save(m);
    }

    private static String activityText(String name, Prepared p) {
        String about = p.subject() == null ? "" : " : " + p.subject();
        return switch (name) {
            case WhatsAppTemplateCatalog.FOLLOW_UP -> "Relance envoyée par WhatsApp" + about;
            case WhatsAppTemplateCatalog.PROPERTY -> "Bien proposé par WhatsApp" + about;
            default -> "Avis demandé après la visite par WhatsApp" + about;
        };
    }
}
