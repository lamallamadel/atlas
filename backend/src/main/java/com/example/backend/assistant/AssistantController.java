package com.example.backend.assistant;

import com.example.backend.ai.NameMask;
import com.example.backend.assistant.AssistantService.ConversationDetail;
import com.example.backend.assistant.AssistantService.ConversationView;
import com.example.backend.assistant.AssistantService.PageContext;
import com.example.backend.assistant.AssistantService.Reply;
import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Assistant Atlas IA : conversations de l'utilisateur connecté (membres de l'agence). */
@RestController
@RequestMapping("/api/v1/assistant")
@PreAuthorize("hasAnyRole('ADMIN','PRO')")
@RequiresFeature(Feature.MODULE_ASSISTANT)
public class AssistantController {

    public record AskRequest(
            Long conversationId,
            @NotBlank @Size(max = 4000) String text,
            @Valid PageRef page,
            @Size(max = 5) List<@Valid PageRef> mentions,
            // Nombre et tailles vérifiés par AssistantAttachments : une erreur de validation ne
            // doit
            // jamais renvoyer ni journaliser le contenu d'un fichier.
            List<AttachmentIn> attachments) {}

    /** Pièce jointe : nom et contenu en base64 (PDF, JPEG, PNG ou WebP ; 10 Mo en tout). */
    public record AttachmentIn(String name, String data) {}

    /** Confirmation d'une carte ; {@code text} : texte modifié (message, titre de tâche). */
    public record ConfirmRequest(@Size(max = 4096) String text) {}

    public record PageRef(@Pattern(regexp = "dossier|annonce") String type, Long id) {}

    public record RenameRequest(@NotBlank @Size(max = 200) String title) {}

    private final AssistantService assistant;
    private final AssistantActions actions;
    private final AssistantSettings settings;
    private final AssistantToday today;
    private final AssistantSchedules schedules;
    private final AssistantSuggest suggest;
    private final AssistantWhatsApp whatsApp;

    public AssistantController(
            AssistantService assistant,
            AssistantActions actions,
            AssistantSettings settings,
            AssistantToday today,
            AssistantSchedules schedules,
            AssistantSuggest suggest,
            AssistantWhatsApp whatsApp) {
        this.assistant = assistant;
        this.actions = actions;
        this.settings = settings;
        this.today = today;
        this.schedules = schedules;
        this.suggest = suggest;
        this.whatsApp = whatsApp;
    }

    public record SettingsBody(
            @jakarta.validation.constraints.NotNull AssistantSettings.SuggestionMode suggestions) {}

    /** Réglages d'Atlas IA de l'agence (suggestion au Tab) ; {@code editable} : administrateur. */
    @GetMapping("/settings")
    public AssistantSettings.AgencySettings agencySettings() {
        return settings.agencySettings();
    }

    @PutMapping("/settings")
    public AssistantSettings.AgencySettings setAgencySettings(
            @Valid @RequestBody SettingsBody body) {
        return settings.setSuggestionMode(body.suggestions());
    }

    /**
     * Suite proposée pour la question tapée (Tab pour l'accepter). {@code completion} null : rien à
     * proposer. La page ouverte n'est donnée au modèle que si l'utilisateur peut la lire.
     */
    @GetMapping("/suggest")
    public AssistantSuggest.Suggestion suggest(
            @RequestParam @Size(max = 500) String text,
            @RequestParam(required = false) String pageType,
            @RequestParam(required = false) Long pageId) {
        NameMask mask = NameMask.numbered();
        String label =
                pageType == null || pageId == null
                        ? null
                        : assistant
                                .pageLabelFor(new PageContext(pageType, pageId), mask)
                                .orElse(null);
        return suggest.suggest(
                text.length() > 500 ? text.substring(0, 500) : text, label, mask);
    }

    public record ScheduleSwitch(
            @jakarta.validation.constraints.NotNull Boolean enabled,
            Boolean email,
            Boolean whatsapp) {}

    /** Tâches programmées de la personne connectée. */
    @GetMapping("/schedules")
    public List<AssistantSchedules.ScheduleView> schedules() {
        return schedules.list();
    }

    /** Active ou coupe une tâche programmée, pour soi seulement. */
    @PutMapping("/schedules/{kind}")
    public AssistantSchedules.ScheduleView setSchedule(
            @PathVariable String kind, @Valid @RequestBody ScheduleSwitch body) {
        return schedules.set(
                kind, body.enabled(), body.email() == null || body.email(), body.whatsapp());
    }

    /** Prépare la page tout de suite et la range dans les conversations (sans e-mail). */
    @PostMapping("/schedules/{kind}/run")
    public AssistantSchedules.RunResult runSchedule(@PathVariable String kind) {
        return schedules.runNow(kind);
    }

    // ------------------------------------------------------------------ WhatsApp (étape 5c)

    /** Numéro WhatsApp de la personne pour Atlas IA, et modèle de l'agence. */
    @GetMapping("/whatsapp")
    public AssistantWhatsApp.Status whatsApp() {
        return whatsApp.status();
    }

    /** Code à envoyer depuis son téléphone au numéro de l'agence (15 minutes). */
    @PostMapping("/whatsapp/link")
    public AssistantWhatsApp.LinkCode linkWhatsApp() {
        return whatsApp.startLink();
    }

    @DeleteMapping("/whatsapp")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlinkWhatsApp() {
        whatsApp.unlink();
    }

    /** L'administrateur prépare le modèle « atlas_ia_page » en brouillon. */
    @PostMapping("/whatsapp/template")
    public AssistantWhatsApp.Status prepareWhatsAppTemplate() {
        return whatsApp.prepareTemplate();
    }

    public record SkillSwitch(@jakarta.validation.constraints.NotNull Boolean enabled) {}

    /** Compétences visibles par l'utilisateur, activées ou non pour l'agence. */
    @GetMapping("/skills")
    public List<AssistantSettings.SkillView> skills() {
        return settings.skills();
    }

    /** Active ou coupe une compétence pour toute l'agence (administrateur, sinon 403). */
    @PutMapping("/skills/{code}")
    public AssistantSettings.SkillView setSkill(
            @PathVariable String code, @Valid @RequestBody SkillSwitch body) {
        return settings.setEnabled(code, body.enabled());
    }

    /** « À traiter aujourd'hui » de l'accueil, tiré des données de l'utilisateur. */
    @GetMapping("/today")
    public List<AssistantToday.Card> today() {
        return today.cards();
    }

    /** Messages envoyés à l'assistant ce mois par l'agence, et le plafond s'il y en a un. */
    @GetMapping("/usage")
    public AssistantSettings.Usage usage() {
        return settings.usage();
    }

    @GetMapping("/conversations")
    public List<ConversationView> list(@RequestParam(required = false) String q) {
        return assistant.list(q);
    }

    @GetMapping("/conversations/{id}")
    public ConversationDetail get(@PathVariable Long id) {
        return assistant.get(id);
    }

    @PatchMapping("/conversations/{id}")
    public ConversationView rename(@PathVariable Long id, @Valid @RequestBody RenameRequest body) {
        return assistant.rename(id, body.title());
    }

    @DeleteMapping("/conversations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        assistant.delete(id);
    }

    /**
     * Pose une question ; 503 {@code ASSISTANT_UNAVAILABLE} si le modèle ne répond pas (rien n'est
     * gardé).
     */
    @PostMapping("/messages")
    public Reply ask(@Valid @RequestBody AskRequest body) {
        PageRef p = body.page();
        return assistant.ask(
                body.conversationId(),
                body.text(),
                p == null ? null : new PageContext(p.type(), p.id()),
                body.mentions() == null
                        ? List.of()
                        : body.mentions().stream()
                                .map(m -> new AssistantService.Mention(m.type(), m.id()))
                                .toList(),
                body.attachments() == null
                        ? List.of()
                        : body.attachments().stream()
                                .map(a -> new AssistantAttachments.Incoming(a.name(), a.data()))
                                .toList());
    }

    /**
     * Fait l'action d'une carte, par la route habituelle. Un refus laisse la carte proposée avec sa
     * raison ({@code outcome}). Une agence en lecture seule reçoit 402 avant.
     */
    @PostMapping("/actions/{id}/confirm")
    public AssistantActions.ActionView confirm(
            @PathVariable Long id, @Valid @RequestBody(required = false) ConfirmRequest body) {
        return actions.confirm(id, body == null ? null : body.text());
    }

    @PostMapping("/actions/{id}/cancel")
    public AssistantActions.ActionView cancel(@PathVariable Long id) {
        return actions.cancel(id);
    }
}
