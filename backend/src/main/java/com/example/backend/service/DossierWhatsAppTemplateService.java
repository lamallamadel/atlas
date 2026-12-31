package com.example.backend.service;

import com.example.backend.dto.MessageCreateRequest;
import com.example.backend.dto.MessageResponse;
import com.example.backend.dto.WhatsAppReplyResponse;
import com.example.backend.dto.WhatsAppTemplateOption;
import com.example.backend.dto.WhatsAppTemplateSendRequest;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OutboundMessageEntity;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.entity.enums.TemplateCategory;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.repository.AnnonceDossierMatchRepository;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.repository.WhatsAppTemplateRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.whatsapptemplates.AutomaticTemplates;
import com.example.backend.whatsapptemplates.TemplateText;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Modèles WhatsApp que l'agent envoie depuis le dossier : tous ceux de l'agence. Contrairement au
 * message libre, un modèle approuvé par Meta part aussi hors de la fenêtre de 24 h.
 *
 * <p>Le texte montré est celui que Meta a approuvé, complété par les données du dossier : l'agent ne
 * le modifie pas. Une proposition commerciale demande l'accord MARKETING confirmé par le client ; un
 * message de suivi, l'accord TRANSACTIONNEL.
 */
@Service
public class DossierWhatsAppTemplateService {

    private static final String MISSING = "MISSING";

    private final DossierRepository dossiers;
    private final AnnonceDossierMatchRepository matches;
    private final ConsentementRepository consents;
    private final WhatsAppProviderConfigRepository configs;
    private final WhatsAppTemplateRepository templates;
    private final TemplateFieldResolver resolver;
    private final OutboundMessageRepository outboundMessages;
    private final OutboundMessageService outbound;
    private final MessageService messages;
    private final ActivityService activities;

    public DossierWhatsAppTemplateService(
            DossierRepository dossiers,
            AnnonceDossierMatchRepository matches,
            ConsentementRepository consents,
            WhatsAppProviderConfigRepository configs,
            WhatsAppTemplateRepository templates,
            TemplateFieldResolver resolver,
            OutboundMessageRepository outboundMessages,
            OutboundMessageService outbound,
            MessageService messages,
            ActivityService activities) {
        this.dossiers = dossiers;
        this.matches = matches;
        this.consents = consents;
        this.configs = configs;
        this.templates = templates;
        this.resolver = resolver;
        this.outboundMessages = outboundMessages;
        this.outbound = outbound;
        this.messages = messages;
        this.activities = activities;
    }

    /**
     * Modèles de l'agence pour ce client, prêts d'abord : texte complété, et ce qui bloque les
     * autres. N'envoie rien. Avec un bien, la relance et la proposition d'Atlas y sont toujours,
     * même si l'agence ne les a pas encore préparées.
     */
    @Transactional(readOnly = true)
    public List<WhatsAppTemplateOption> options(Long dossierId, Long annonceId) {
        Dossier dossier = requireDossier(dossierId);
        List<WhatsAppTemplate> mine =
                templates.findByOrgIdOrderByTitleAscLanguageDesc(dossier.getOrgId()).stream()
                        .filter(t -> t.getStatus() != TemplateStatus.INACTIVE)
                        .filter(t -> !WhatsAppTemplateCatalog.AUTOMATIC.contains(t.getName()))
                        .toList();
        Stream<Candidate> missing =
                annonceId == null
                        ? Stream.empty()
                        : Stream.of(
                                        WhatsAppTemplateCatalog.PROPERTY,
                                        WhatsAppTemplateCatalog.FOLLOW_UP)
                                .flatMap(n -> WhatsAppTemplateCatalog.versions(n).stream())
                                .filter(
                                        e ->
                                                mine.stream()
                                                        .noneMatch(
                                                                t ->
                                                                        t.getName().equals(e.name())
                                                                                && t.getLanguage()
                                                                                        .equals(
                                                                                                e
                                                                                                        .language())))
                                .map(Candidate::of);
        return Stream.concat(mine.stream().map(Candidate::of), missing)
                .map(c -> option(prepare(dossier, c, annonceId)))
                .sorted(Comparator.comparing(o -> !o.blockers().isEmpty()))
                .toList();
    }

    /** Un seul modèle, préparé ou non par l'agence : pour les campagnes. */
    @Transactional(readOnly = true)
    public WhatsAppTemplateOption option(Long dossierId, String name, String language) {
        Dossier dossier = requireDossier(dossierId);
        return option(prepare(dossier, candidate(dossier, name, language), null));
    }

    private static WhatsAppTemplateOption option(Prepared p) {
        Candidate c = p.candidate();
        return new WhatsAppTemplateOption(
                c.id(),
                c.name(),
                c.title(),
                c.language(),
                c.category().name(),
                c.status() == null ? MISSING : c.status().name(),
                p.text(),
                p.blockers());
    }

    @Transactional
    public WhatsAppReplyResponse send(Long dossierId, WhatsAppTemplateSendRequest request) {
        Dossier dossier = requireDossier(dossierId);
        Candidate candidate =
                candidate(
                        dossier,
                        request == null ? null : request.name(),
                        request == null ? null : request.language());
        Prepared p = prepare(dossier, candidate, request.annonceId());
        if (!p.blockers().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, p.blockers().get(0));
        }
        Map<String, Object> payload =
                AutomaticTemplates.payload(candidate.language(), candidate.text(), p.values());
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
                        candidate.name(),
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
        meta.put("template", candidate.name());
        activities.logActivity(dossierId, ActivityType.MESSAGE_SENT, activityText(p), meta);
        return new WhatsAppReplyResponse(sent.getId(), saved.getId(), sent.getStatus().name());
    }

    // ---------- préparation ----------

    /**
     * Modèle de l'agence, ou modèle d'Atlas qu'elle n'a pas encore préparé.
     *
     * @param status null si l'agence ne l'a pas
     */
    private record Candidate(
            Long id,
            String name,
            String title,
            String language,
            TemplateCategory category,
            TemplateStatus status,
            TemplateText text) {

        static Candidate of(WhatsAppTemplate t) {
            return new Candidate(
                    t.getId(),
                    t.getName(),
                    t.getTitle(),
                    t.getLanguage(),
                    t.getCategory(),
                    t.getStatus(),
                    TemplateText.of(t));
        }

        static Candidate of(WhatsAppTemplateCatalog.Entry e) {
            return new Candidate(
                    null,
                    e.name(),
                    e.label(),
                    e.language(),
                    e.category(),
                    null,
                    TemplateText.parse(e.source()));
        }
    }

    /**
     * @param match suivi du bien concerné, mis à jour à l'envoi (null sans bien)
     * @param key clé anti-doublon du message
     */
    private record Prepared(
            Candidate candidate,
            List<String> values,
            String text,
            AnnonceDossierMatch match,
            String subject,
            ConsentementType consent,
            String key,
            List<String> blockers) {}

    private Candidate candidate(Dossier dossier, String name, String language) {
        if (name == null || language == null || WhatsAppTemplateCatalog.AUTOMATIC.contains(name)) {
            throw unknown();
        }
        return templates
                .findByOrgIdAndNameAndLanguage(dossier.getOrgId(), name, language)
                .map(Candidate::of)
                .or(() -> WhatsAppTemplateCatalog.find(name, language).map(Candidate::of))
                .orElseThrow(DossierWhatsAppTemplateService::unknown);
    }

    private static ResponseStatusException unknown() {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Ce modèle ou cette langue n'existe pas.");
    }

    private Prepared prepare(Dossier dossier, Candidate c, Long annonceId) {
        boolean proposal = WhatsAppTemplateCatalog.PROPERTY.equals(c.name());
        TemplateFieldResolver.Resolved found =
                resolver.resolve(
                        dossier,
                        c.text().fields(),
                        c.language(),
                        annonceId,
                        WhatsAppTemplateCatalog.VISIT_FEEDBACK.equals(c.name()));
        String missing =
                proposal && found.match() == null
                        ? "Choisissez d'abord un bien pour ce client."
                        : found.missing();
        List<String> values =
                found.values().stream().map(AutomaticTemplates::parameter).toList();
        ConsentementType consent =
                c.category() == TemplateCategory.MARKETING
                        ? ConsentementType.MARKETING
                        : ConsentementType.TRANSACTIONNEL;
        String key = key(dossier, c, found, annonceId);

        List<String> blockers = new ArrayList<>();
        if (!configs.findByOrgId(dossier.getOrgId())
                .map(WhatsAppProviderConfig::getEnabled)
                .orElse(false)) {
            blockers.add("Le WhatsApp de l'agence n'est pas relié.");
        }
        String state = stateProblem(c.status());
        if (state != null) {
            blockers.add(state);
        } else if (!c.text().fillable()) {
            blockers.add(
                    "Atlas ne sait pas remplir ce modèle : l'administrateur ou un manager doit le"
                            + " réécrire.");
        }
        if (dossier.getLeadPhone() == null || dossier.getLeadPhone().isBlank()) {
            blockers.add("Ce dossier n'a pas de numéro de téléphone.");
        }
        if (missing != null) {
            blockers.add(missing);
        }
        String refusal = consentProblem(dossier.getId(), consent);
        if (refusal != null) {
            blockers.add(refusal);
        }
        if (outboundMessages.findByOrgIdAndIdempotencyKey(dossier.getOrgId(), key).isPresent()) {
            blockers.add(
                    WhatsAppTemplateCatalog.VISIT_FEEDBACK.equals(c.name())
                            ? "Son avis sur cette visite a déjà été demandé."
                            : "Ce message lui a déjà été envoyé aujourd'hui.");
        }
        return new Prepared(
                c,
                values,
                missing == null && c.text().fillable() ? c.text().fill(values) : null,
                found.match(),
                found.subject(),
                consent,
                key,
                blockers);
    }

    /** Une fois par jour et par modèle ; un avis, une fois par visite ; un bien, une fois par bien. */
    private static String key(
            Dossier d, Candidate c, TemplateFieldResolver.Resolved found, Long annonceId) {
        return switch (c.name()) {
            case WhatsAppTemplateCatalog.FOLLOW_UP ->
                    "tpl-follow-up-" + d.getId() + "-" + LocalDate.now();
            case WhatsAppTemplateCatalog.PROPERTY ->
                    "tpl-property-" + d.getId() + "-" + annonceId + "-" + LocalDate.now();
            case WhatsAppTemplateCatalog.VISIT_FEEDBACK ->
                    "tpl-visit-feedback-" + found.lastVisitId();
            default -> "tpl-" + d.getId() + "-" + c.name() + "-" + LocalDate.now();
        };
    }

    private static String stateProblem(TemplateStatus status) {
        if (status == null || status == TemplateStatus.DRAFT) {
            return "Ce modèle n'est pas encore approuvé par Meta : l'administrateur ou un manager"
                    + " doit l'envoyer.";
        }
        return switch (status) {
            case APPROVED -> null;
            case PENDING -> "Ce modèle n'est pas encore approuvé par Meta : réponse attendue sous 24 h.";
            case REJECTED -> "Ce modèle a été refusé par Meta : il doit être corrigé.";
            case PAUSED -> "Meta a mis ce modèle en pause.";
            default -> "Ce modèle est retiré.";
        };
    }

    // ---------- vérifications ----------

    /** Le client de ce dossier a confirmé son accord pour recevoir des propositions. */
    public boolean marketingConfirmed(Long dossierId) {
        return consentProblem(dossierId, ConsentementType.MARKETING) == null;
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

    private Dossier requireDossier(Long dossierId) {
        String orgId = TenantContext.getOrgId();
        return dossiers.findById(dossierId)
                .filter(d -> orgId != null && orgId.equals(d.getOrgId()))
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Dossier introuvable."));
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

    private static String activityText(Prepared p) {
        String about = p.subject() == null ? "" : " : " + p.subject();
        return switch (p.candidate().name()) {
            case WhatsAppTemplateCatalog.FOLLOW_UP -> "Relance envoyée par WhatsApp" + about;
            case WhatsAppTemplateCatalog.PROPERTY -> "Bien proposé par WhatsApp" + about;
            case WhatsAppTemplateCatalog.VISIT_FEEDBACK ->
                    "Avis demandé après la visite par WhatsApp" + about;
            default -> "Modèle « " + p.candidate().title() + " » envoyé par WhatsApp";
        };
    }
}
