package com.example.backend.assistant;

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
            @Size(max = 5) List<@Valid PageRef> mentions) {}

    /** Confirmation d'une carte ; {@code text} : texte modifié (message, titre de tâche). */
    public record ConfirmRequest(@Size(max = 4096) String text) {}

    public record PageRef(@Pattern(regexp = "dossier|annonce") String type, Long id) {}

    public record RenameRequest(@NotBlank @Size(max = 200) String title) {}

    private final AssistantService assistant;
    private final AssistantActions actions;

    public AssistantController(AssistantService assistant, AssistantActions actions) {
        this.assistant = assistant;
        this.actions = actions;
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
