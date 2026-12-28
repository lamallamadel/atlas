package com.example.backend.assistant;

import com.example.backend.agenda.AgendaRules;
import com.example.backend.assistant.AssistantBrainClient.Tool;
import com.example.backend.dto.AppointmentCreateRequest;
import com.example.backend.dto.DossierResponse;
import com.example.backend.dto.DossierStatusPatchRequest;
import com.example.backend.dto.DossierTransitionsResponse;
import com.example.backend.dto.TaskCreateRequest;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.TaskPriority;
import com.example.backend.service.AppointmentService;
import com.example.backend.service.DossierService;
import com.example.backend.service.DossierWhatsAppService;
import com.example.backend.service.TaskService;
import com.example.backend.service.WhatsAppSessionWindowService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.example.backend.workflow.approval.StatusChangeApprovalService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Actions de l'assistant (étape 2). Le modèle ne fait que <em>proposer</em> : chaque outil {@code
 * proposer_*} vérifie ce qu'il peut (dossier lisible, passage permis, fenêtre WhatsApp) et prépare
 * une carte ; rien ne bouge. L'action n'est faite qu'au clic « Confirmer » de l'auteur de la
 * conversation, par le service qu'utilise l'écran (accord du client, validation d'un manager,
 * agence en lecture seule par {@code SubscriptionGuard}).
 */
@Component
public class AssistantActions {

    private static final Logger log = LoggerFactory.getLogger(AssistantActions.class);

    /** Cartes au plus par réponse : au-delà, le modèle doit demander à l'utilisateur. */
    static final int MAX_PER_ANSWER = 3;

    static final int MAX_MESSAGE = 4096;
    private static final DateTimeFormatter INPUT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter SHOWN =
            DateTimeFormatter.ofPattern("EEEE d MMMM 'à' HH:mm", Locale.FRENCH);

    static final Set<String> NAMES =
            Set.of(
                    "proposer_whatsapp",
                    "proposer_tache",
                    "proposer_rendez_vous",
                    "proposer_statut");

    /** Ce que l'assistant a préparé, avant d'être gardé avec sa réponse. */
    public record Proposal(
            String kind, Long dossierId, Map<String, Object> payload, String summary) {}

    /** Carte telle que l'écran la montre. {@code text} : texte modifiable (message, tâche). */
    public record ActionView(
            Long id,
            String kind,
            String summary,
            String text,
            String status,
            String outcome,
            String link,
            boolean editable) {}

    private final DossierService dossiers;
    private final DossierWhatsAppService whatsApp;
    private final WhatsAppSessionWindowService sessionWindow;
    private final TaskService tasks;
    private final AppointmentService appointments;
    private final ObjectProvider<StatusChangeApprovalService> approvals;
    private final AssistantActionRepository actions;
    private final TransactionTemplate tx;
    private final ObjectMapper json = new ObjectMapper();

    public AssistantActions(
            DossierService dossiers,
            DossierWhatsAppService whatsApp,
            WhatsAppSessionWindowService sessionWindow,
            TaskService tasks,
            AppointmentService appointments,
            ObjectProvider<StatusChangeApprovalService> approvals,
            AssistantActionRepository actions,
            TransactionTemplate tx) {
        this.dossiers = dossiers;
        this.whatsApp = whatsApp;
        this.sessionWindow = sessionWindow;
        this.tasks = tasks;
        this.appointments = appointments;
        this.approvals = approvals;
        this.actions = actions;
        this.tx = tx;
    }

    // ------------------------------------------------------------------ outils

    public List<Tool> tools() {
        String rule =
                " Rien n'est fait : une carte est montrée à l'utilisateur, qui confirme ou annule."
                        + " Ne dis jamais que c'est fait.";
        return List.of(
                AssistantTools.tool(
                        "proposer_whatsapp",
                        "Prépare un message WhatsApp au client d'un dossier." + rule,
                        Map.of(
                                "dossier_id", AssistantTools.num("Identifiant du dossier"),
                                "texte", AssistantTools.str("Texte du message, au client"))),
                AssistantTools.tool(
                        "proposer_tache",
                        "Prépare une tâche pour l'utilisateur, liée ou non à un dossier." + rule,
                        Map.of(
                                "titre", AssistantTools.str("Ce qu'il faut faire, en une ligne"),
                                "echeance",
                                        AssistantTools.str(
                                                "Échéance AAAA-MM-JJ HH:mm (facultatif)"),
                                "dossier_id",
                                        AssistantTools.num("Identifiant du dossier (facultatif)"))),
                AssistantTools.tool(
                        "proposer_rendez_vous",
                        "Prépare un rendez-vous (visite, signature, appel) avec le client d'un dossier."
                                + rule,
                        Map.of(
                                "dossier_id", AssistantTools.num("Identifiant du dossier"),
                                "debut", AssistantTools.str("Début AAAA-MM-JJ HH:mm"),
                                "duree_minutes",
                                        AssistantTools.num("Durée en minutes, 60 par défaut"),
                                "lieu", AssistantTools.str("Lieu (facultatif)"),
                                "objet", AssistantTools.str("Objet du rendez-vous (facultatif)"))),
                AssistantTools.tool(
                        "proposer_statut",
                        "Prépare le passage d'un dossier à un autre statut. Le code doit être l'un"
                                + " des passages_possibles donnés par lire_dossier."
                                + rule,
                        Map.of(
                                "dossier_id", AssistantTools.num("Identifiant du dossier"),
                                "statut_code", AssistantTools.str("Code du statut visé"),
                                "raison",
                                        AssistantTools.str(
                                                "Code de la raison, si le passage en demande une"))));
    }

    /**
     * Prépare une carte. Une demande impossible (dossier hors des droits, statut non permis,
     * fenêtre WhatsApp fermée) lève {@link IllegalArgumentException} avec une phrase pour le
     * modèle.
     */
    public Proposal propose(String name, Map<String, Object> in) {
        return switch (name) {
            case "proposer_whatsapp" -> whatsAppProposal(in);
            case "proposer_tache" -> taskProposal(in);
            case "proposer_rendez_vous" -> appointmentProposal(in);
            case "proposer_statut" -> statusProposal(in);
            default -> throw new IllegalArgumentException("Outil inconnu.");
        };
    }

    private Proposal whatsAppProposal(Map<String, Object> in) {
        DossierResponse d = dossier(in);
        String text = required(in, "texte", "Le texte du message manque.");
        if (text.length() > MAX_MESSAGE) {
            throw new IllegalArgumentException("Message trop long pour WhatsApp.");
        }
        if (d.getLeadPhone() == null || d.getLeadPhone().isBlank()) {
            throw new IllegalArgumentException("Ce dossier n'a pas de numéro de téléphone.");
        }
        if (!sessionWindow.isWithinSessionWindow(TenantContext.getOrgId(), d.getLeadPhone())) {
            throw new IllegalArgumentException(
                    "Le client n'a pas écrit depuis plus de 24 h : WhatsApp refuse un message libre."
                            + " Propose plutôt de l'appeler ou une tâche de rappel.");
        }
        return new Proposal(
                AssistantAction.WHATSAPP,
                d.getId(),
                Map.of("texte", text),
                "Envoyer un WhatsApp à " + name(d));
    }

    private Proposal taskProposal(Map<String, Object> in) {
        String title = required(in, "titre", "Le titre de la tâche manque.");
        if (title.length() > 200) {
            title = title.substring(0, 200);
        }
        LocalDateTime due = optionalDate(in, "echeance");
        Long dossierId = null;
        String about = "";
        if (in.get("dossier_id") != null) {
            DossierResponse d = dossier(in);
            dossierId = d.getId();
            about = " (dossier " + name(d) + ")";
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("titre", title);
        if (due != null) {
            payload.put("echeance", due.format(INPUT));
        }
        return new Proposal(
                AssistantAction.TACHE,
                dossierId,
                payload,
                "Créer une tâche" + (due != null ? " pour le " + due.format(SHOWN) : "") + about);
    }

    private Proposal appointmentProposal(Map<String, Object> in) {
        DossierResponse d = dossier(in);
        LocalDateTime start = optionalDate(in, "debut");
        if (start == null) {
            throw new IllegalArgumentException(
                    "Le début du rendez-vous manque (AAAA-MM-JJ HH:mm).");
        }
        if (start.isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("Ce moment est déjà passé.");
        }
        int minutes =
                in.get("duree_minutes") instanceof Number n
                        ? Math.max(15, Math.min(240, n.intValue()))
                        : 60;
        try {
            AgendaRules.checkAppointment(
                    start, start.plusMinutes(minutes), LocalDateTime.now(), false);
        } catch (ResponseStatusException e) {
            throw new IllegalArgumentException(AgendaRules.sentence(e.getReason()));
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("debut", start.format(INPUT));
        payload.put("duree_minutes", minutes);
        Optional.ofNullable(AssistantTools.text(in, "lieu")).ifPresent(l -> payload.put("lieu", l));
        Optional.ofNullable(AssistantTools.text(in, "objet"))
                .ifPresent(o -> payload.put("objet", o));
        return new Proposal(
                AssistantAction.RENDEZ_VOUS,
                d.getId(),
                payload,
                "Planifier un rendez-vous avec "
                        + name(d)
                        + " le "
                        + start.format(SHOWN)
                        + " ("
                        + minutes
                        + " min)"
                        + (payload.containsKey("lieu") ? ", " + payload.get("lieu") : ""));
    }

    private Proposal statusProposal(Map<String, Object> in) {
        DossierResponse d = dossier(in);
        String code = required(in, "statut_code", "Le statut visé manque.");
        DossierTransitionsResponse t = dossiers.transitions(d.getId());
        DossierTransitionsResponse.Option option =
                t.transitions().stream()
                        .filter(o -> o.statusCode().equalsIgnoreCase(code))
                        .findFirst()
                        .orElseThrow(
                                () ->
                                        new IllegalArgumentException(
                                                "Ce passage n'est pas permis depuis « "
                                                        + t.statusLabel()
                                                        + " ». Lis passages_possibles avec lire_dossier."));
        if ("WON".equals(option.stage())
                && DossierWorkflowCatalog.concludesWithPrice(t.caseType())) {
            throw new IllegalArgumentException(
                    "« "
                            + option.label()
                            + " » demande le prix final et la date : l'utilisateur doit conclure"
                            + " depuis la page du dossier.");
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("statut_code", option.statusCode());
        payload.put("libelle", option.label());
        if (option.requires() != null && option.requires().contains("lossReason")) {
            String reason = AssistantTools.text(in, "raison");
            var known = option.reasons().stream().filter(r -> r.code().equals(reason)).findFirst();
            if (known.isEmpty()) {
                throw new IllegalArgumentException(
                        "Ce passage demande une raison parmi : "
                                + String.join(
                                        ", ",
                                        option.reasons().stream()
                                                .map(r -> r.code() + " (" + r.label() + ")")
                                                .toList())
                                + ". Demande-la à l'utilisateur.");
            }
            payload.put("raison", reason);
            payload.put("raison_libelle", known.get().label());
        } else if (option.requires() != null
                && option.requires().stream().anyMatch(r -> !"lossReason".equals(r))) {
            throw new IllegalArgumentException(
                    "Ce passage se fait depuis la page du dossier (il faut d'abord préparer : "
                            + String.join(", ", option.requires())
                            + ").");
        }
        return new Proposal(
                AssistantAction.STATUT,
                d.getId(),
                payload,
                "Passer le dossier de "
                        + name(d)
                        + " à « "
                        + option.label()
                        + " »"
                        + (payload.containsKey("raison_libelle")
                                ? " (" + payload.get("raison_libelle") + ")"
                                : "")
                        + (option.needsApproval() ? ", après validation d'un manager" : ""));
    }

    // ------------------------------------------------------------------ cartes

    AssistantAction store(Proposal p, Long conversationId, Long messageId, String orgId) {
        AssistantAction a = new AssistantAction();
        a.setOrgId(orgId);
        a.setConversationId(conversationId);
        a.setMessageId(messageId);
        a.setUserId(user());
        a.setKind(p.kind());
        a.setDossierId(p.dossierId());
        a.setPayload(write(p.payload()));
        a.setSummary(cut(p.summary(), 300));
        a.setLink(p.dossierId() != null ? "/pro/dossiers/" + p.dossierId() : null);
        return actions.save(a);
    }

    public ActionView view(AssistantAction a) {
        Map<String, Object> p = read(a.getPayload());
        String text =
                switch (a.getKind()) {
                    case AssistantAction.WHATSAPP -> (String) p.get("texte");
                    case AssistantAction.TACHE -> (String) p.get("titre");
                    case AssistantAction.RENDEZ_VOUS -> (String) p.get("objet");
                    default -> null;
                };
        boolean editable =
                AssistantAction.PROPOSEE.equals(a.getStatus())
                        && (AssistantAction.WHATSAPP.equals(a.getKind())
                                || AssistantAction.TACHE.equals(a.getKind()));
        return new ActionView(
                a.getId(),
                a.getKind(),
                a.getSummary(),
                text,
                a.getStatus(),
                a.getOutcome(),
                a.getLink(),
                editable);
    }

    /**
     * Fait l'action, par le service de l'écran. Un refus (accord du client, fenêtre WhatsApp,
     * passage devenu impossible) laisse la carte proposée avec sa raison : l'utilisateur peut
     * réessayer ou annuler.
     */
    public ActionView confirm(Long id, String editedText) {
        AssistantAction pending = own(id);
        if (!AssistantAction.PROPOSEE.equals(pending.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "ACTION_ALREADY_DECIDED");
        }
        Map<String, Object> payload = read(pending.getPayload());
        if (editedText != null && !editedText.isBlank()) {
            String t = editedText.strip();
            if (AssistantAction.WHATSAPP.equals(pending.getKind())) {
                if (t.length() > MAX_MESSAGE) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "TEXT_TOO_LONG");
                }
                payload.put("texte", t);
            } else if (AssistantAction.TACHE.equals(pending.getKind())) {
                payload.put("titre", cut(t, 200));
            }
        }
        try {
            return tx.execute(
                    s -> {
                        AssistantAction a = own(id);
                        String[] done = run(a, payload);
                        a.setPayload(write(payload));
                        a.setStatus(AssistantAction.FAITE);
                        a.setOutcome(done[0]);
                        if (done[1] != null) {
                            a.setLink(done[1]);
                        }
                        return view(actions.saveAndFlush(a));
                    });
        } catch (RuntimeException e) {
            String reason = refusal(e);
            log.debug("Action {} refusée : {}", id, e.toString());
            return tx.execute(
                    s -> {
                        AssistantAction a = own(id);
                        a.setOutcome(cut(reason, 500));
                        return view(actions.saveAndFlush(a));
                    });
        }
    }

    public ActionView cancel(Long id) {
        return tx.execute(
                s -> {
                    AssistantAction a = own(id);
                    if (!AssistantAction.PROPOSEE.equals(a.getStatus())) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT, "ACTION_ALREADY_DECIDED");
                    }
                    a.setStatus(AssistantAction.ANNULEE);
                    a.setOutcome("Annulé.");
                    return view(actions.saveAndFlush(a));
                });
    }

    /** Fait l'action ; renvoie le résultat à montrer et, s'il change, le lien. */
    private String[] run(AssistantAction a, Map<String, Object> p) {
        switch (a.getKind()) {
            case AssistantAction.WHATSAPP -> {
                whatsApp.reply(a.getDossierId(), (String) p.get("texte"));
                return new String[] {"Message WhatsApp envoyé.", null};
            }
            case AssistantAction.TACHE -> {
                TaskCreateRequest r = new TaskCreateRequest();
                r.setDossierId(a.getDossierId());
                r.setAssignedTo(user());
                r.setTitle((String) p.get("titre"));
                r.setPriority(TaskPriority.MEDIUM);
                if (p.get("echeance") != null) {
                    r.setDueDate(LocalDateTime.parse((String) p.get("echeance"), INPUT));
                }
                tasks.create(r);
                return new String[] {
                    "Tâche créée.", a.getDossierId() == null ? "/pro/tasks" : null
                };
            }
            case AssistantAction.RENDEZ_VOUS -> {
                LocalDateTime start = LocalDateTime.parse((String) p.get("debut"), INPUT);
                AppointmentCreateRequest r = new AppointmentCreateRequest();
                r.setDossierId(a.getDossierId());
                r.setStartTime(start);
                r.setEndTime(start.plusMinutes(((Number) p.get("duree_minutes")).longValue()));
                r.setLocation((String) p.get("lieu"));
                r.setNotes((String) p.get("objet"));
                r.setAssignedTo(user());
                r.setStatus(AppointmentStatus.SCHEDULED);
                appointments.create(r);
                return new String[] {
                    "Rendez-vous planifié.",
                    "/pro/dossiers/" + a.getDossierId() + "?onglet=rendezvous"
                };
            }
            case AssistantAction.STATUT -> {
                DossierStatusPatchRequest r = new DossierStatusPatchRequest();
                r.setStatusCode((String) p.get("statut_code"));
                r.setLossReason((String) p.get("raison"));
                dossiers.refuseWonWithoutSale(a.getDossierId(), r);
                StatusChangeApprovalService approval = approvals.getIfAvailable();
                if (approval != null && approval.requestIfNeeded(a.getDossierId(), r).isPresent()) {
                    return new String[] {"Demande envoyée à un manager pour validation.", null};
                }
                dossiers.patchStatus(a.getDossierId(), r);
                return new String[] {"Dossier passé à « " + p.get("libelle") + " ».", null};
            }
            default -> throw new IllegalStateException("Action inconnue : " + a.getKind());
        }
    }

    /** Raison lisible d'un refus ; jamais de détail technique. */
    private static String refusal(RuntimeException e) {
        if (e instanceof ResponseStatusException r
                && r.getReason() != null
                && !r.getReason().matches("[A-Z_]+")) {
            return AgendaRules.sentence(r.getReason());
        }
        if (e instanceof ResponseStatusException r
                && r.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
            return "Introuvable, ou hors de vos droits.";
        }
        if (e instanceof jakarta.persistence.EntityNotFoundException) {
            return "Introuvable, ou hors de vos droits.";
        }
        String m = e.getMessage();
        if (m != null && m.length() < 200 && !m.contains("Exception") && !m.contains("\n")) {
            return "Refusé : " + m;
        }
        return "L'action n'a pas pu être faite. Réessayez, ou faites-la depuis la page du dossier.";
    }

    // ------------------------------------------------------------------ outils internes

    private AssistantAction own(Long id) {
        return actions.findByIdAndUserId(id, user())
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "ACTION_NOT_FOUND"));
    }

    private DossierResponse dossier(Map<String, Object> in) {
        Object v = in.get("dossier_id");
        long id;
        try {
            id = v instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Identifiant du dossier manquant ou illisible.");
        }
        return dossiers.getById(id);
    }

    private static String name(DossierResponse d) {
        return d.getLeadName() != null ? d.getLeadName() : "dossier " + d.getId();
    }

    private static String required(Map<String, Object> in, String key, String missing) {
        String v = AssistantTools.text(in, key);
        if (v == null) {
            throw new IllegalArgumentException(missing);
        }
        return v;
    }

    private static LocalDateTime optionalDate(Map<String, Object> in, String key) {
        String v = AssistantTools.text(in, key);
        if (v == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(
                    v.replace('T', ' ').substring(0, Math.min(16, v.length())), INPUT);
        } catch (DateTimeParseException | StringIndexOutOfBoundsException e) {
            throw new IllegalArgumentException(
                    "Date attendue au format AAAA-MM-JJ HH:mm : " + key + ".");
        }
    }

    private String write(Map<String, Object> payload) {
        try {
            return json.writeValueAsString(payload);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Map<String, Object> read(String payload) {
        try {
            return json.readValue(payload, new TypeReference<LinkedHashMap<String, Object>>() {});
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    private static String user() {
        return CurrentUser.id()
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.FORBIDDEN, "USER_REQUIRED"));
    }
}
