package com.example.backend.assistant;

import com.example.backend.ai.AiField;
import com.example.backend.ai.AiSettings;
import com.example.backend.ai.KnownNames;
import com.example.backend.ai.NameMask;
import com.example.backend.assistant.AssistantBrainClient.Message;
import com.example.backend.assistant.AssistantBrainClient.Tool;
import com.example.backend.assistant.AssistantBrainClient.ToolCall;
import com.example.backend.assistant.AssistantBrainClient.TurnRequest;
import com.example.backend.assistant.AssistantBrainClient.TurnResponse;
import com.example.backend.dto.AnnonceResponse;
import com.example.backend.dto.DossierResponse;
import com.example.backend.security.AccessPolicy;
import com.example.backend.service.AnnonceService;
import com.example.backend.service.DossierService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Conversations avec Atlas IA (étape 1 : lecture seule). Le serveur tient la boucle : le modèle
 * demande des outils, le serveur les exécute avec les droits de l'utilisateur et lui renvoie les
 * résultats, jusqu'à une réponse ou {@link #MAX_TURNS} tours. Rien n'est gardé si la réponse
 * n'aboutit pas.
 */
@Service
public class AssistantService {

    static final int MAX_TURNS = 6;
    static final int HISTORY = 20;
    static final int MAX_RESULT_CHARS = 20_000;
    private static final ZoneId MOROCCO = ZoneId.of("Africa/Casablanca");
    private static final DateTimeFormatter TODAY =
            DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", Locale.FRENCH);

    public record PageContext(String type, Long id) {}

    public record MessageView(
            Long id,
            String role,
            String content,
            List<String> consulted,
            LocalDateTime createdAt,
            List<AssistantActions.ActionView> actions,
            List<AssistantAttachments.Kept> attachments) {}

    /** Dossier ou annonce cité avec @ dans la question. */
    public record Mention(String type, Long id) {}

    public record ConversationView(Long id, String title, LocalDateTime updatedAt) {}

    public record ConversationDetail(Long id, String title, List<MessageView> messages) {}

    public record Reply(ConversationView conversation, MessageView question, MessageView answer) {}

    private final AssistantConversationRepository conversations;
    private final AssistantMessageRepository messages;
    private final AssistantBrainClient brain;
    private final AssistantTools tools;
    private final AssistantActions actions;
    private final AssistantActionRepository actionRows;
    private final AssistantSettings settings;
    private final DossierService dossiers;
    private final AnnonceService annonces;
    private final TransactionTemplate tx;
    private final AiSettings ai;
    private final KnownNames knownNames;
    private final ObjectMapper json = new ObjectMapper();

    public AssistantService(
            AssistantConversationRepository conversations,
            AssistantMessageRepository messages,
            AssistantBrainClient brain,
            AssistantTools tools,
            AssistantActions actions,
            AssistantActionRepository actionRows,
            AssistantSettings settings,
            DossierService dossiers,
            AnnonceService annonces,
            TransactionTemplate tx,
            AiSettings ai,
            KnownNames knownNames) {
        this.conversations = conversations;
        this.messages = messages;
        this.brain = brain;
        this.tools = tools;
        this.actions = actions;
        this.actionRows = actionRows;
        this.settings = settings;
        this.dossiers = dossiers;
        this.annonces = annonces;
        this.tx = tx;
        this.ai = ai;
        this.knownNames = knownNames;
    }

    public List<ConversationView> list(String q) {
        String like =
                q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
        return conversations.findForUser(user(), like, PageRequest.of(0, 50)).stream()
                .map(AssistantService::view)
                .toList();
    }

    public ConversationDetail get(Long id) {
        AssistantConversation c = own(id);
        Map<Long, List<AssistantActions.ActionView>> cards = new HashMap<>();
        for (AssistantAction a : actionRows.findByConversationIdOrderByIdAsc(c.getId())) {
            cards.computeIfAbsent(a.getMessageId(), k -> new ArrayList<>()).add(actions.view(a));
        }
        return new ConversationDetail(
                c.getId(),
                c.getTitle(),
                messages.findByConversationIdOrderByIdAsc(c.getId()).stream()
                        .map(m -> view(m, cards.getOrDefault(m.getId(), List.of())))
                        .toList());
    }

    public ConversationView rename(Long id, String title) {
        return tx.execute(
                s -> {
                    AssistantConversation c = own(id);
                    c.setTitle(title(title));
                    return view(conversations.save(c));
                });
    }

    public void delete(Long id) {
        tx.executeWithoutResult(
                s -> {
                    AssistantConversation c = own(id);
                    actionRows.deleteByConversation(c.getId());
                    messages.deleteByConversation(c.getId());
                    conversations.delete(c);
                    conversations.flush();
                });
    }

    /** Pose une question ; crée la conversation si {@code conversationId} est absent. */
    public Reply ask(Long conversationId, String text, PageContext page, List<Mention> mentions) {
        return ask(conversationId, text, page, mentions, List.of());
    }

    /**
     * Pose une question avec ses pièces jointes (PDF, photos), lues par le modèle pour cette
     * réponse seulement : seuls leurs noms, types et tailles restent avec la question.
     */
    public Reply ask(
            Long conversationId,
            String text,
            PageContext page,
            List<Mention> mentions,
            List<AssistantAttachments.Incoming> files) {
        requireAi(files != null && !files.isEmpty());
        List<AssistantAttachments.Checked> attached = AssistantAttachments.check(files);
        String question = text.trim();
        // Les noms et coordonnées restent chez Atlas : le modèle ne voit que des repères.
        NameMask mask = NameMask.numbered();
        List<Message> clear = new ArrayList<>();
        if (conversationId != null) {
            List<AssistantMessage> past =
                    messages.findByConversationIdOrderByIdAsc(own(conversationId).getId());
            for (AssistantMessage m :
                    past.subList(Math.max(0, past.size() - HISTORY), past.size())) {
                clear.add(
                        AssistantMessage.USER.equals(m.getRole())
                                ? Message.user(withFormerAttachments(m))
                                : Message.assistant(m.getContent(), null));
            }
        }
        List<String> said = new ArrayList<>(clear.stream().map(Message::text).toList());
        said.add(question);
        String context = context(page, mentions, mask);
        knownNames.addTo(mask, said);
        List<Message> transcript = new ArrayList<>();
        clear.forEach(
                m ->
                        transcript.add(
                                "user".equals(m.role())
                                        ? Message.user(mask.mask(m.text()))
                                        : Message.assistant(mask.mask(m.text()), null)));
        transcript.add(
                Message.user(
                        mask.mask(question),
                        attached.stream()
                                .map(
                                        a ->
                                                new AssistantBrainClient.Attachment(
                                                        a.name(), a.mediaType(), a.data()))
                                .toList()));

        Set<String> consulted = new LinkedHashSet<>();
        List<AssistantActions.Proposal> proposals = new ArrayList<>();
        settings.requireQuota();
        // Une compétence coupée par l'administrateur retire son outil.
        Set<String> off = settings.disabledTools();
        List<Tool> offered = new ArrayList<>(tools.available());
        offered.addAll(actions.tools());
        offered.removeIf(t -> off.contains(t.name()));
        Set<String> allowed = new java.util.HashSet<>();
        offered.forEach(t -> allowed.add(t.name()));
        String answer = null;
        for (int turn = 0; turn < MAX_TURNS && answer == null; turn++) {
            TurnResponse r;
            // L'administrateur peut couper l'IA pendant la réponse.
            requireAi(!attached.isEmpty());
            try {
                r =
                        brain.turn(new TurnRequest(transcript, offered, context))
                                .orElseThrow(AssistantService::unavailable);
            } catch (AssistantBrainClient.AttachmentUnsupported e) {
                throw new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "ATTACHMENT_UNSUPPORTED");
            }
            List<ToolCall> calls = r.toolCalls() == null ? List.of() : r.toolCalls();
            if (calls.isEmpty()) {
                answer = mask.unmask(r.text());
                break;
            }
            transcript.add(Message.assistant(r.text(), calls));
            for (ToolCall masked : calls) {
                ToolCall call =
                        new ToolCall(masked.id(), masked.name(), mask.unmask(masked.input()));
                // « A consulté » ne liste que les lectures ; une carte se montre elle-même.
                if (!AssistantActions.NAMES.contains(call.name())) {
                    consulted.add(call.name());
                }
                Object out =
                        !allowed.contains(call.name())
                                ? Map.of("erreur", "Outil non disponible pour cet utilisateur.")
                                : AssistantActions.NAMES.contains(call.name())
                                        ? propose(call, proposals)
                                        : tools.run(call.name(), call.input());
                learnNames(mask, out);
                transcript.add(Message.tool(call.id(), result(mask.maskResult(out))));
            }
        }
        if (answer == null || answer.isBlank()) {
            throw unavailable();
        }
        String finalAnswer = answer.trim();
        return tx.execute(
                s -> {
                    AssistantConversation c =
                            conversationId != null
                                    ? own(conversationId)
                                    : newConversation(question);
                    conversations.saveAndFlush(touch(c));
                    AssistantMessage q =
                            save(
                                    c,
                                    AssistantMessage.USER,
                                    question,
                                    null,
                                    AssistantAttachments.keep(attached));
                    AssistantMessage a =
                            save(
                                    c,
                                    AssistantMessage.ASSISTANT,
                                    finalAnswer,
                                    String.join(",", consulted));
                    List<AssistantActions.ActionView> cards = new ArrayList<>();
                    for (AssistantActions.Proposal p : proposals) {
                        cards.add(
                                actions.view(actions.store(p, c.getId(), a.getId(), c.getOrgId())));
                    }
                    return new Reply(view(c), view(q, List.of()), view(a, cards));
                });
    }

    // ------------------------------------------------------------------

    /**
     * Prépare une carte ; rien n'est fait. Le modèle apprend que l'utilisateur doit confirmer, et
     * jamais n'annonce l'action comme faite.
     */
    private Object propose(ToolCall call, List<AssistantActions.Proposal> proposals) {
        if (proposals.size() >= AssistantActions.MAX_PER_ANSWER) {
            return Map.of(
                    "erreur",
                    "Trois cartes au plus par réponse. Demande à l'utilisateur de confirmer celles-ci d'abord.");
        }
        if (!AssistantActions.NAMES.contains(call.name())) {
            return Map.of("erreur", "Outil non disponible pour cet utilisateur.");
        }
        try {
            AssistantActions.Proposal p =
                    actions.propose(call.name(), call.input() == null ? Map.of() : call.input());
            proposals.add(p);
            return Map.of(
                    "carte",
                    proposals.size(),
                    "resume",
                    p.summary(),
                    "etat",
                    "Carte montrée à l'utilisateur. Rien n'est fait tant qu'il n'a pas cliqué sur"
                            + " « Confirmer » ; dis-lui de vérifier la carte, ne dis pas que c'est fait.");
        } catch (IllegalArgumentException e) {
            return Map.of("erreur", e.getMessage());
        } catch (RuntimeException e) {
            return Map.of("erreur", "Introuvable, ou hors de vos droits.");
        }
    }

    /** 403 tant que l'administrateur n'a pas allumé l'IA, ou n'a pas permis les fichiers. */
    private void requireAi(boolean withFiles) {
        String orgId = TenantContext.getOrgId();
        if (!ai.available(orgId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AI_DISABLED");
        }
        if (withFiles && !ai.of(orgId).files()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AI_FILES_DISABLED");
        }
    }

    /** Cherche dans les textes libres d'un outil (notes, activités) les clients connus d'Atlas. */
    private void learnNames(NameMask mask, Object out) {
        if (out instanceof Map<?, ?> m) {
            List<String> texts = new ArrayList<>();
            if (m.get("notes") instanceof String notes) {
                texts.add(notes);
            }
            if (m.get("resume") instanceof String summary) {
                texts.add(summary);
            }
            if (m.get("activites") instanceof List<?> l) {
                l.forEach(
                        a -> {
                            if (a instanceof Map<?, ?> line && line.get("texte") instanceof String t) {
                                texts.add(t);
                            }
                        });
            }
            if (!texts.isEmpty()) {
                knownNames.addTo(mask, texts);
            }
        }
    }

    /** Libellé d'une page que l'utilisateur peut lire, sans le nom du client. */
    public Optional<String> pageLabelFor(PageContext page, NameMask mask) {
        return pageLabel(page, mask);
    }

    private String context(PageContext page, List<Mention> mentions, NameMask mask) {
        StringBuilder sb = new StringBuilder();
        sb.append("Nous sommes le ")
                .append(LocalDateTime.now(MOROCCO).format(TODAY))
                .append(" (heure du Maroc).\n");
        sb.append("Utilisateur : ")
                .append(mask.register(CurrentUser.displayName().orElse("inconnu"), NameMask.MEMBER))
                .append(
                        AccessPolicy.isAdmin()
                                ? ", administrateur de l'agence."
                                : AccessPolicy.isManagerOrAdmin() ? ", manager." : ", agent.")
                .append('\n');
        pageLabel(page, mask).ifPresent(l -> sb.append("Page ouverte : ").append(l).append('\n'));
        if (mentions != null) {
            mentions.stream()
                    .limit(5)
                    .map(m -> pageLabel(new PageContext(m.type(), m.id()), mask))
                    .flatMap(Optional::stream)
                    .forEach(l -> sb.append("Cité par l'utilisateur : ").append(l).append('\n'));
        }
        return sb.toString();
    }

    /** La page ouverte, seulement si l'utilisateur peut la lire. */
    private Optional<String> pageLabel(PageContext page, NameMask mask) {
        if (page == null || page.id() == null || page.type() == null) {
            return Optional.empty();
        }
        try {
            if ("dossier".equals(page.type())) {
                DossierResponse d = dossiers.getById(page.id());
                return Optional.of(
                        "le dossier "
                                + d.getId()
                                + " ("
                                + (d.getLeadName() == null || hidden(AiField.CLIENT)
                                        ? "client"
                                        : mask.register(d.getLeadName(), NameMask.CLIENT))
                                + "), lien /pro/dossiers/"
                                + d.getId());
            }
            if ("annonce".equals(page.type())) {
                AnnonceResponse a = annonces.getById(page.id());
                return Optional.of(
                        "l'annonce "
                                + a.getId()
                                + " ("
                                + (hidden(AiField.LISTINGS) ? "bien" : mask.mask(a.getTitle()))
                                + "), lien /pro/annonces/"
                                + a.getId());
            }
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    private boolean hidden(AiField field) {
        return ai.fieldsOff().contains(field);
    }

    private String result(Object value) {
        try {
            String s = json.writeValueAsString(value);
            return s.length() <= MAX_RESULT_CHARS
                    ? s
                    : s.substring(0, MAX_RESULT_CHARS) + "…(coupé)";
        } catch (Exception e) {
            return "{\"erreur\":\"Résultat illisible.\"}";
        }
    }

    private AssistantConversation own(Long id) {
        return conversations
                .findByIdAndUserId(id, user())
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "CONVERSATION_NOT_FOUND"));
    }

    private AssistantConversation newConversation(String question) {
        AssistantConversation c = new AssistantConversation();
        c.setOrgId(TenantContext.getOrgId());
        c.setUserId(user());
        c.setTitle(title(question));
        return c;
    }

    private static AssistantConversation touch(AssistantConversation c) {
        c.setUpdatedAt(LocalDateTime.now());
        return c;
    }

    private AssistantMessage save(
            AssistantConversation c, String role, String content, String used) {
        return save(c, role, content, used, null);
    }

    private AssistantMessage save(
            AssistantConversation c, String role, String content, String used, String attached) {
        AssistantMessage m = new AssistantMessage();
        m.setAttachments(attached);
        m.setOrgId(c.getOrgId());
        m.setConversationId(c.getId());
        m.setRole(role);
        m.setContent(content);
        m.setTools(used == null || used.isEmpty() ? null : used);
        return messages.save(m);
    }

    private static String title(String text) {
        String t = text.trim().replaceAll("\\s+", " ");
        return t.length() <= 80 ? t : t.substring(0, 79) + "…";
    }

    private static String user() {
        return CurrentUser.id()
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.FORBIDDEN, "USER_REQUIRED"));
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "ASSISTANT_UNAVAILABLE");
    }

    private static ConversationView view(AssistantConversation c) {
        return new ConversationView(c.getId(), c.getTitle(), c.getUpdatedAt());
    }

    private static MessageView view(AssistantMessage m, List<AssistantActions.ActionView> cards) {
        List<String> used =
                m.getTools() == null
                        ? List.of()
                        : java.util.Arrays.stream(m.getTools().split(","))
                                .map(t -> AssistantTools.LABELS.getOrDefault(t, t))
                                .distinct()
                                .toList();
        return new MessageView(
                m.getId(),
                m.getRole(),
                m.getContent(),
                used,
                m.getCreatedAt(),
                cards,
                AssistantAttachments.read(m.getAttachments()));
    }

    /** Une question passée rappelle au modèle ses pièces jointes, qu'il ne peut plus relire. */
    private static String withFormerAttachments(AssistantMessage m) {
        List<AssistantAttachments.Kept> kept = AssistantAttachments.read(m.getAttachments());
        if (kept.isEmpty()) {
            return m.getContent();
        }
        String names =
                String.join(", ", kept.stream().map(AssistantAttachments.Kept::name).toList());
        return "(Pièces jointes à cette question, plus disponibles : "
                + names
                + ".)\n"
                + m.getContent();
    }
}
