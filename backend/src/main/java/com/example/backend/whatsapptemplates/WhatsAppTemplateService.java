package com.example.backend.whatsapptemplates;

import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.TemplateCategory;
import com.example.backend.entity.enums.TemplateSource;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.exception.ResourceNotFoundException;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.repository.WhatsAppTemplateRepository;
import com.example.backend.util.TenantContext;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Modèles WhatsApp de l'agence (SF-09) : l'administrateur ou un manager les écrit et les envoie à
 * Meta ; les agents s'en servent depuis le dossier ({@code DossierWhatsAppTemplateService}).
 *
 * <p>L'état vient toujours de Meta : sans compte relié, rien n'est noté « en attente ».
 */
@Service
public class WhatsAppTemplateService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppTemplateService.class);

    public static final String NOT_CONNECTED =
            "Le WhatsApp de l'agence n'est pas relié : l'administrateur le relie dans Paramètres,"
                    + " Intégrations.";
    public static final String ACCOUNT_MISSING =
            "Il manque l'identifiant du compte WhatsApp Business : l'administrateur l'ajoute dans"
                    + " Paramètres, Intégrations, WhatsApp.";
    private static final String PATH = "/pro/parametres/modeles-whatsapp?modele=";
    private static final Set<String> LANGUAGES = Set.of("fr", "ar");

    /**
     * @param translationOf modèle dont celui-ci est l'autre langue ; null pour un nouveau modèle
     */
    public record Write(
            String title,
            TemplateCategory category,
            String language,
            String text,
            Long translationOf) {}

    /**
     * @param text texte en service, avec ses parties nommées
     * @param draft texte retouché, pas encore envoyé ; null si rien n'attend
     * @param automatic Atlas l'envoie tout seul : ses parties variables ne changent pas
     */
    public record View(
            Long id,
            String name,
            String title,
            TemplateSource source,
            String language,
            TemplateCategory category,
            TemplateStatus status,
            String text,
            String draft,
            boolean automatic,
            boolean sentToMeta,
            String rejectionReason,
            LocalDateTime submittedAt,
            LocalDateTime checkedAt,
            LocalDateTime updatedAt) {}

    /**
     * @param offered l'agence peut la choisir ; sinon elle ne sert qu'aux messages automatiques
     */
    public record Field(
            String code, String label, String exampleFr, String exampleAr, boolean offered) {}

    public record LibraryEntry(
            String name,
            String title,
            TemplateCategory category,
            List<String> languages,
            String text,
            boolean automatic) {}

    /**
     * @param connection READY, NOT_CONNECTED ou ACCOUNT_ID_MISSING
     */
    public record Overview(
            String connection,
            List<View> templates,
            List<LibraryEntry> library,
            List<Field> fields) {}

    private final WhatsAppTemplateRepository templates;
    private final WhatsAppProviderConfigRepository configs;
    private final MetaTemplateClient meta;
    private final ApplicationEventPublisher events;
    private final String publicBaseUrl;

    public WhatsAppTemplateService(
            WhatsAppTemplateRepository templates,
            WhatsAppProviderConfigRepository configs,
            MetaTemplateClient meta,
            ApplicationEventPublisher events,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl) {
        this.templates = templates;
        this.configs = configs;
        this.meta = meta;
        this.events = events;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    // ------------------------------------------------------------------ lecture

    @Transactional(readOnly = true)
    public Overview overview() {
        String org = org();
        List<WhatsAppTemplate> mine = templates.findByOrgIdOrderByTitleAscLanguageDesc(org);
        List<LibraryEntry> library =
                WhatsAppTemplateCatalog.ENTRIES.stream()
                        .filter(e -> "fr".equals(e.language()))
                        .filter(e -> mine.stream().noneMatch(t -> t.getName().equals(e.name())))
                        .map(
                                e ->
                                        new LibraryEntry(
                                                e.name(),
                                                e.label(),
                                                e.category(),
                                                WhatsAppTemplateCatalog.versions(e.name()).stream()
                                                        .map(v -> v.language())
                                                        .toList(),
                                                e.source(),
                                                automatic(e.name())))
                        .toList();
        List<Field> fields =
                Arrays.stream(TemplateField.values())
                        .map(
                                f ->
                                        new Field(
                                                f.name(),
                                                f.label(),
                                                f.example("fr", publicBaseUrl),
                                                f.example("ar", publicBaseUrl),
                                                f.offered()))
                        .toList();
        return new Overview(
                connection(org), mine.stream().map(this::view).toList(), library, fields);
    }

    private String connection(String org) {
        Optional<WhatsAppProviderConfig> config =
                configs.findByOrgId(org).filter(c -> Boolean.TRUE.equals(c.getEnabled()));
        return config.isEmpty()
                ? "NOT_CONNECTED"
                : blank(config.get().getBusinessAccountId()) ? "ACCOUNT_ID_MISSING" : "READY";
    }

    public View view(WhatsAppTemplate t) {
        Object draft = t.getDraft() == null ? null : t.getDraft().get("text");
        return new View(
                t.getId(),
                t.getName(),
                t.getTitle(),
                t.getSource(),
                t.getLanguage(),
                t.getCategory(),
                t.getStatus(),
                TemplateText.of(t).source(),
                draft == null ? null : draft.toString(),
                automatic(t.getName()),
                t.getWhatsAppTemplateId() != null,
                t.getRejectionReason(),
                t.getSubmittedAt(),
                t.getCheckedAt(),
                t.getUpdatedAt());
    }

    // ------------------------------------------------------------------ écriture

    @Transactional
    public View create(Write w) {
        String org = org();
        if (w.language() == null || !LANGUAGES.contains(w.language())) {
            throw new IllegalArgumentException("Choisissez la langue : français ou arabe.");
        }
        WhatsAppTemplate t = new WhatsAppTemplate();
        t.setOrgId(org);
        t.setLanguage(w.language());
        t.setStatus(TemplateStatus.DRAFT);
        if (w.translationOf() != null) {
            WhatsAppTemplate origin = require(w.translationOf());
            if (templates
                    .findByOrgIdAndNameAndLanguage(org, origin.getName(), w.language())
                    .isPresent()) {
                throw conflict("Ce modèle existe déjà dans cette langue.");
            }
            t.setName(origin.getName());
            t.setTitle(origin.getTitle());
            t.setSource(origin.getSource());
            t.setCategory(origin.getCategory());
        } else {
            t.setTitle(title(w.title()));
            t.setName(technicalName(org, t.getTitle()));
            t.setSource(TemplateSource.AGENCY);
            t.setCategory(category(w.category()));
        }
        write(t, parse(t, w.text()));
        return view(templates.save(t));
    }

    /**
     * Ajoute un modèle de la bibliothèque, dans chacune de ses langues, en brouillon. Un modèle déjà
     * présent n'est pas touché, et rien n'est envoyé à Meta.
     */
    @Transactional
    public List<View> prepare(String name) {
        String org = org();
        List<WhatsAppTemplateCatalog.Entry> versions = WhatsAppTemplateCatalog.versions(name);
        if (versions.isEmpty()) {
            throw new IllegalArgumentException("Atlas ne fournit pas ce modèle.");
        }
        return versions.stream()
                .map(
                        e ->
                                templates
                                        .findByOrgIdAndNameAndLanguage(org, name, e.language())
                                        .orElseGet(
                                                () -> {
                                                    WhatsAppTemplate t = e.draft(publicBaseUrl);
                                                    t.setOrgId(org);
                                                    t.setStatus(TemplateStatus.DRAFT);
                                                    return templates.save(t);
                                                }))
                .map(this::view)
                .toList();
    }

    @Transactional
    public View update(Long id, Write w) {
        WhatsAppTemplate t = lock(id);
        if (t.getStatus() == TemplateStatus.PENDING) {
            throw conflict("Meta relit ce modèle : attendez sa réponse avant de le modifier.");
        }
        if (t.getStatus() == TemplateStatus.INACTIVE) {
            throw conflict("Ce modèle est retiré : remettez-le avant de le modifier.");
        }
        TemplateText text = parse(t, w.text());
        TemplateCategory category = w.category() == null ? t.getCategory() : category(w.category());
        if (category != t.getCategory()) {
            // Meta garde la catégorie d'un modèle qu'il a approuvé, et la même dans chaque langue.
            if (t.getSource() == TemplateSource.ATLAS || sentSomewhere(t)) {
                throw conflict(
                        "L'usage de ce modèle ne change plus : créez-en un nouveau pour un autre"
                                + " usage.");
            }
            siblings(t).forEach(s -> s.setCategory(category));
        }
        if (!blank(w.title()) && t.getSource() == TemplateSource.AGENCY) {
            String title = title(w.title());
            siblings(t).forEach(s -> s.setTitle(title));
        }
        if (t.getStatus() == TemplateStatus.APPROVED || t.getStatus() == TemplateStatus.PAUSED) {
            boolean same = text.source().equals(TemplateText.of(t).source());
            t.setDraft(same ? null : Map.of("text", text.source()));
        } else {
            write(t, text);
        }
        return view(templates.saveAndFlush(t));
    }

    /** Envoie à Meta un nouveau modèle, ou le texte retouché d'un modèle qu'il connaît déjà. */
    @Transactional
    public View submit(Long id) {
        WhatsAppTemplate t = lock(id);
        boolean known = t.getWhatsAppTemplateId() != null;
        boolean retouched = t.getDraft() != null;
        if (t.getStatus() == TemplateStatus.PENDING) {
            throw conflict("Ce modèle est déjà chez Meta : attendez sa réponse.");
        }
        if (t.getStatus() == TemplateStatus.INACTIVE
                || (t.getStatus() == TemplateStatus.APPROVED && !retouched)) {
            throw conflict("Il n'y a rien à envoyer pour ce modèle.");
        }
        WhatsAppProviderConfig config = account(t.getOrgId());
        if (retouched) {
            write(t, parse(t, String.valueOf(t.getDraft().get("text"))));
        }
        TemplateText text = TemplateText.of(t);
        if (!text.fillable()) {
            throw conflict(
                    "Atlas ne sait pas remplir ce texte : réécrivez-le en choisissant ses parties"
                            + " dans la liste.");
        }
        // Texte relu avec les exemples du jour, dans la langue du modèle.
        write(t, text);
        if (known) {
            meta.edit(config, t.getWhatsAppTemplateId(), t.getComponents());
            t.setStatus(TemplateStatus.PENDING);
        } else {
            MetaTemplateClient.Remote remote = meta.create(config, t);
            t.setWhatsAppTemplateId(remote.id());
            t.setStatus(remote.status());
            if (remote.category() != null) {
                t.setCategory(remote.category());
            }
        }
        t.setDraft(null);
        t.setRejectionReason(null);
        t.setSubmittedAt(LocalDateTime.now());
        t.setCheckedAt(LocalDateTime.now());
        return view(templates.saveAndFlush(t));
    }

    /** Ne sert plus nulle part ; Meta le garde (un nom supprimé y reste bloqué 30 jours). */
    @Transactional
    public View withdraw(Long id) {
        WhatsAppTemplate t = lock(id);
        if (t.getStatus() == TemplateStatus.PENDING) {
            throw conflict("Meta relit ce modèle : attendez sa réponse avant de le retirer.");
        }
        t.setStatus(TemplateStatus.INACTIVE);
        return view(templates.saveAndFlush(t));
    }

    /** Un modèle remis reprend l'état que Meta lui donne aujourd'hui. */
    @Transactional
    public View restore(Long id) {
        WhatsAppTemplate t = lock(id);
        if (t.getStatus() != TemplateStatus.INACTIVE) {
            return view(t);
        }
        if (t.getWhatsAppTemplateId() == null) {
            t.setStatus(TemplateStatus.DRAFT);
        } else {
            List<MetaTemplateClient.Remote> remotes = meta.list(account(t.getOrgId()));
            t.setStatus(TemplateStatus.PENDING);
            read(t, remotes, false);
        }
        return view(templates.saveAndFlush(t));
    }

    @Transactional
    public void delete(Long id) {
        WhatsAppTemplate t = lock(id);
        if (t.getWhatsAppTemplateId() != null) {
            throw conflict("Meta connaît ce modèle : retirez-le au lieu de le supprimer.");
        }
        templates.delete(t);
    }

    // ------------------------------------------------------------------ réponses de Meta

    /** Relit chez Meta l'état de tous les modèles envoyés de l'agence. */
    @Transactional
    public Overview refresh() {
        refresh(org());
        return overview();
    }

    @Transactional
    public void refresh(String org) {
        List<MetaTemplateClient.Remote> remotes = meta.list(account(org));
        for (WhatsAppTemplate t : templates.findByOrgIdOrderByTitleAscLanguageDesc(org)) {
            if (t.getWhatsAppTemplateId() != null && t.getStatus() != TemplateStatus.INACTIVE) {
                read(t, remotes, true);
                templates.save(t);
            }
        }
    }

    private void read(
            WhatsAppTemplate t, List<MetaTemplateClient.Remote> remotes, boolean announce) {
        Optional<MetaTemplateClient.Remote> remote =
                remotes.stream().filter(r -> t.getWhatsAppTemplateId().equals(r.id())).findFirst();
        if (remote.isEmpty()) {
            // Supprimé chez Meta, ou l'agence a changé de compte WhatsApp : il faut le renvoyer.
            t.setWhatsAppTemplateId(null);
            t.setStatus(TemplateStatus.DRAFT);
            t.setCheckedAt(LocalDateTime.now());
            return;
        }
        apply(
                t,
                remote.get().status(),
                remote.get().category(),
                remote.get().rejectedReason(),
                announce);
    }

    /**
     * Décision de Meta reçue par le webhook signé.
     *
     * @param org agence dont la signature a été vérifiée
     */
    @Transactional
    public void onMetaDecision(
            String org, String templateId, String event, String category, String reason) {
        TemplateStatus status = MetaTemplateClient.status(event);
        templates.findByWhatsAppTemplateId(templateId).stream()
                .filter(t -> org.equals(t.getOrgId()) && t.getStatus() != TemplateStatus.INACTIVE)
                .findFirst()
                .ifPresentOrElse(
                        t -> {
                            apply(t, status, MetaTemplateClient.category(category), reason, true);
                            templates.save(t);
                        },
                        () -> log.info("Décision de Meta sur un modèle inconnu d'Atlas ({})", org));
    }

    private void apply(
            WhatsAppTemplate t,
            TemplateStatus status,
            TemplateCategory category,
            String reason,
            boolean announce) {
        t.setCheckedAt(LocalDateTime.now());
        if (category != null) {
            // Meta peut reclasser un message en marketing : l'accord demandé au client change.
            t.setCategory(category);
        }
        if (status == null) {
            return;
        }
        boolean changed = t.getStatus() != status;
        t.setStatus(status);
        t.setRejectionReason(
                status == TemplateStatus.REJECTED || status == TemplateStatus.PAUSED
                        ? (reason == null || "NONE".equalsIgnoreCase(reason) ? null : reason)
                        : null);
        String news =
                switch (status) {
                    case APPROVED -> "est approuvé : vos agents peuvent l'envoyer.";
                    case REJECTED -> "est refusé par Meta : ouvrez-le pour voir quoi corriger.";
                    case PAUSED -> "est mis en pause par Meta : il ne part plus pour le moment.";
                    default -> null;
                };
        if (announce && changed && news != null) {
            events.publishEvent(
                    AgencyAlert.of(
                            t.getOrgId(),
                            "Modèle WhatsApp",
                            "« " + t.getTitle() + " » " + news,
                            PATH + t.getId()));
        }
    }

    // ------------------------------------------------------------------ règles

    private TemplateText parse(WhatsAppTemplate t, String source) {
        TemplateText text = TemplateText.parse(source);
        if (automatic(t.getName())) {
            List<TemplateField> expected = automaticFields(t);
            if (!text.fields().equals(expected)) {
                throw new IllegalArgumentException(
                        "Atlas envoie ce message tout seul : gardez les mêmes parties, dans le même"
                                + " ordre ("
                                + String.join(
                                        ", ", expected.stream().map(TemplateField::label).toList())
                                + ").");
            }
        } else if (text.fields().stream().anyMatch(f -> !f.offered())) {
            throw new IllegalArgumentException(
                    "Une partie de ce texte ne sert qu'aux messages automatiques : retirez-la.");
        }
        return text;
    }

    private static List<TemplateField> automaticFields(WhatsAppTemplate t) {
        return WhatsAppTemplateCatalog.find(t.getName(), t.getLanguage())
                .or(() -> WhatsAppTemplateCatalog.versions(t.getName()).stream().findFirst())
                .map(WhatsAppTemplateCatalog.Entry::fields)
                .orElse(List.of());
    }

    private void write(WhatsAppTemplate t, TemplateText text) {
        t.setComponents(text.components(t.getLanguage(), publicBaseUrl));
        t.setVariables(text.codes());
    }

    private WhatsAppProviderConfig account(String org) {
        WhatsAppProviderConfig config =
                configs.findByOrgId(org)
                        .filter(c -> Boolean.TRUE.equals(c.getEnabled()))
                        .orElseThrow(() -> conflict(NOT_CONNECTED));
        if (blank(config.getBusinessAccountId())) {
            throw conflict(ACCOUNT_MISSING);
        }
        return config;
    }

    private List<WhatsAppTemplate> siblings(WhatsAppTemplate t) {
        return templates.findByOrgIdOrderByTitleAscLanguageDesc(t.getOrgId()).stream()
                .filter(s -> s.getName().equals(t.getName()))
                .toList();
    }

    private boolean sentSomewhere(WhatsAppTemplate t) {
        return siblings(t).stream().anyMatch(s -> s.getWhatsAppTemplateId() != null);
    }

    private String technicalName(String org, String title) {
        String base =
                Normalizer.normalize(title, Normalizer.Form.NFD)
                        .replaceAll("\\p{M}", "")
                        .toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-z0-9]+", "_")
                        .replaceAll("^_+|_+$", "");
        base = base.isEmpty() ? "modele" : base.substring(0, Math.min(base.length(), 60));
        String name = base;
        for (int i = 2;
                templates.existsByOrgIdAndName(org, name)
                        || !WhatsAppTemplateCatalog.versions(name).isEmpty();
                i++) {
            name = base + "_" + i;
        }
        return name;
    }

    private static String title(String value) {
        String title = value == null ? "" : value.strip();
        if (title.isEmpty() || title.length() > 120) {
            throw new IllegalArgumentException("Donnez un titre au modèle (120 caractères au plus).");
        }
        return title;
    }

    private static TemplateCategory category(TemplateCategory c) {
        if (c != TemplateCategory.MARKETING && c != TemplateCategory.UTILITY) {
            throw new IllegalArgumentException(
                    "Choisissez l'usage : suivi du dossier ou proposition commerciale.");
        }
        return c;
    }

    private static boolean automatic(String name) {
        return WhatsAppTemplateCatalog.AUTOMATIC.contains(name);
    }

    private WhatsAppTemplate require(Long id) {
        return templates
                .findById(id)
                .filter(t -> org().equals(t.getOrgId()))
                .orElseThrow(() -> new ResourceNotFoundException("Modèle introuvable."));
    }

    private WhatsAppTemplate lock(Long id) {
        return templates
                .lock(id, org())
                .orElseThrow(() -> new ResourceNotFoundException("Modèle introuvable."));
    }

    private static String org() {
        String org = TenantContext.getOrgId();
        if (org == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        return org;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
