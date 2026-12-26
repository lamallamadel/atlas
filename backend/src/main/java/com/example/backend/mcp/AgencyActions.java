package com.example.backend.mcp;

import com.example.backend.assistant.AssistantTools;
import com.example.backend.billing.SubscriptionService;
import com.example.backend.dto.AppointmentCreateRequest;
import com.example.backend.dto.AppointmentResponse;
import com.example.backend.dto.TaskCreateRequest;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.ReminderStrategy;
import com.example.backend.entity.enums.TaskPriority;
import com.example.backend.oauthapps.OAuthScope;
import com.example.backend.publicapi.ApiIdempotency;
import com.example.backend.publicapi.ApiIdempotencyRepository;
import com.example.backend.publicapi.PublicApiLeadService;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.service.AppointmentService;
import com.example.backend.service.DossierAssignmentService;
import com.example.backend.service.DossierService;
import com.example.backend.service.TaskService;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityNotFoundException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Écritures internes d'un membre depuis son assistant (SF-29, lot 2) : tâche, rendez-vous, note,
 * lead, attribution d'un dossier (manager et administrateur, D-MCP-11). Rien ne part vers un client et aucun statut ne change (D-MCP-02). Un même appel répété dans
 * les deux minutes (délai dépassé côté assistant) rend la première réponse sans rien réécrire.
 */
@Component
public class AgencyActions {

    static final Duration REPEAT = Duration.ofMinutes(2);

    private static final DateTimeFormatter INPUT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String NOT_FOUND = "Introuvable, ou hors de vos droits.";

    static final String TEAM = "equipe";
    static final String ASSIGN = "attribuer_dossier";

    private final TaskService tasks;
    private final AppointmentService appointments;
    private final AppointmentRepository appointmentRows;
    private final DossierService dossiers;
    private final DossierAssignmentService assignments;
    private final TeamDirectoryService directory;
    private final PublicApiLeadService leads;
    private final SubscriptionService subscriptions;
    private final ApiIdempotencyRepository repeats;
    private final ObjectMapper json;
    private final TransactionTemplate transaction;

    public AgencyActions(
            TaskService tasks,
            AppointmentService appointments,
            AppointmentRepository appointmentRows,
            DossierService dossiers,
            DossierAssignmentService assignments,
            TeamDirectoryService directory,
            PublicApiLeadService leads,
            SubscriptionService subscriptions,
            ApiIdempotencyRepository repeats,
            ObjectMapper json,
            PlatformTransactionManager transactions) {
        this.tasks = tasks;
        this.appointments = appointments;
        this.appointmentRows = appointmentRows;
        this.dossiers = dossiers;
        this.assignments = assignments;
        this.directory = directory;
        this.leads = leads;
        this.subscriptions = subscriptions;
        this.repeats = repeats;
        this.json = json;
        this.transaction = new TransactionTemplate(transactions);
    }

    List<McpTool> tools() {
        List<McpTool> tools = new ArrayList<>(forEveryone());
        if (AccessPolicy.canAssign()) {
            tools.add(
                    new McpTool(
                            TEAM,
                            "Équipe",
                            "Membres actifs de l'agence, avec l'identifiant à donner à"
                                    + " attribuer_dossier. « vous » marque le membre connecté.",
                            Map.of("type", "object", "properties", Map.of()),
                            OAuthScope.DOSSIERS_ASSIGN,
                            true));
            tools.add(
                    writing(
                            ASSIGN,
                            "Attribuer un dossier",
                            "Confie un dossier à un membre de l'agence, ou le change de main. Le"
                                    + " membre est prévenu dans Atlas, pas le client.",
                            OAuthScope.DOSSIERS_ASSIGN,
                            properties(
                                    "dossier_id", "integer", "Identifiant du dossier",
                                    "membre_id", "string", "Identifiant donné par l'outil equipe"),
                            "dossier_id",
                            "membre_id"));
        }
        return tools;
    }

    private static List<McpTool> forEveryone() {
        return List.of(
                writing(
                        "creer_tache",
                        "Créer une tâche",
                        "Crée une tâche pour le membre connecté, liée ou non à un dossier.",
                        OAuthScope.TASKS_WRITE,
                        properties(
                                "titre", "string", "Ce qu'il faut faire, en une ligne",
                                "echeance", "string", "Échéance AAAA-MM-JJ HH:mm (facultatif)",
                                "dossier_id", "integer", "Identifiant du dossier (facultatif)",
                                "description", "string", "Précisions (facultatif)"),
                        "titre"),
                writing(
                        "creer_rendez_vous",
                        "Créer un rendez-vous",
                        "Inscrit un rendez-vous à l'agenda du membre connecté, sur un dossier. Le"
                                + " client n'est pas prévenu et ne recevra pas de rappel"
                                + " automatique : dis-le au membre.",
                        OAuthScope.APPOINTMENTS_WRITE,
                        properties(
                                "dossier_id", "integer", "Identifiant du dossier",
                                "debut", "string", "Début AAAA-MM-JJ HH:mm",
                                "fin", "string", "Fin AAAA-MM-JJ HH:mm (une heure par défaut)",
                                "lieu", "string", "Lieu (facultatif)",
                                "notes", "string", "Objet du rendez-vous (facultatif)"),
                        "dossier_id",
                        "debut"),
                writing(
                        "ajouter_note",
                        "Ajouter une note",
                        "Ajoute une note interne à l'historique d'un dossier.",
                        OAuthScope.DOSSIERS_WRITE,
                        properties(
                                "dossier_id", "integer", "Identifiant du dossier",
                                "texte", "string", "Texte de la note"),
                        "dossier_id",
                        "texte"),
                writing(
                        "creer_lead",
                        "Créer un lead",
                        "Crée le dossier d'un nouveau contact (téléphone ou e-mail obligatoire). Si"
                                + " un dossier ouvert a déjà ce contact, la demande y est ajoutée"
                                + " en note. Aucun message n'est envoyé au contact.",
                        OAuthScope.DOSSIERS_WRITE,
                        properties(
                                "nom", "string", "Nom du contact",
                                "telephone", "string", "Téléphone",
                                "email", "string", "Adresse e-mail",
                                "projet", "string", "Ce que cherche le contact (facultatif)"),
                        "nom"));
    }

    /** @param assistant nom de l'assistant connecté, gardé comme source d'un lead */
    McpToolResult run(String tool, Map<String, Object> input, Long grantId, String assistant) {
        try {
            return McpToolResult.of(
                    transaction.execute(s -> once(tool, input, grantId, assistant)));
        } catch (DataIntegrityViolationException e) {
            return McpToolResult.error(
                    "La même demande est déjà en cours. Vérifie dans Atlas avant de recommencer.");
        } catch (EntityNotFoundException e) {
            return McpToolResult.error(NOT_FOUND);
        } catch (ResponseStatusException e) {
            return McpToolResult.error(
                    e.getStatusCode().value() == HttpStatus.NOT_FOUND.value()
                                    || e.getReason() == null
                            ? NOT_FOUND
                            : e.getReason());
        } catch (IllegalArgumentException e) {
            return McpToolResult.error("Refusé : " + e.getMessage());
        }
    }

    private Map<String, Object> once(
            String tool, Map<String, Object> input, Long grantId, String assistant) {
        String orgId = TenantContext.getOrgId();
        subscriptions.requireWritable(orgId);
        if (ASSIGN.equals(tool)) {
            // Rejouer une attribution ne change rien ; la garder en mémoire ferait ignorer un retour
            // au premier choix.
            return assign(orgId, input);
        }
        String hash = hash(input);
        String key = "mcp:" + grantId + ":" + tool + ":" + hash;
        LocalDateTime now = LocalDateTime.now();
        var seen = repeats.findByOrgIdAndIdempotencyKey(orgId, key);
        if (seen.isPresent()) {
            if (!seen.get().expired(now)) {
                return seen.get().getResponseBody();
            }
            repeats.delete(seen.get());
            repeats.flush();
        }
        // Enregistrée avant l'écriture : un second appel simultané bute sur la clé unique.
        ApiIdempotency row =
                repeats.saveAndFlush(
                        new ApiIdempotency(orgId, null, key, hash, now, REPEAT));
        Map<String, Object> done =
                switch (tool) {
                    case "creer_tache" -> task(input);
                    case "creer_rendez_vous" -> appointment(input);
                    case "ajouter_note" -> note(orgId, input, assistant);
                    case "creer_lead" -> lead(orgId, input, assistant);
                    default -> throw new IllegalArgumentException("outil inconnu.");
                };
        row.answer(200, done);
        return done;
    }

    /** Membres actifs, sans leurs coordonnées. */
    McpToolResult team() {
        AccessPolicy.requireCanAssign();
        String me = CurrentUser.id().orElse(null);
        List<Map<String, Object>> members = new ArrayList<>();
        for (TeamMemberResponse m : directory.team(TenantContext.getOrgId()).members()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("membre_id", m.userId());
            row.put("nom", AgencyToolset.masked(name(m)));
            row.put("role", m.role() == null ? "" : m.role());
            row.put("vous", m.userId().equals(me));
            members.add(row);
        }
        return McpToolResult.of(Map.of("membres", members));
    }

    private Map<String, Object> assign(String orgId, Map<String, Object> in) {
        AccessPolicy.requireCanAssign();
        Long dossierId = dossierId(in);
        String memberId = required(in, "membre_id", 255);
        // Annuaire injoignable : le service accepterait l'identifiant sans le vérifier.
        TeamMemberResponse member =
                directory
                        .team(orgId)
                        .find(memberId)
                        .orElseThrow(
                                () ->
                                        new IllegalArgumentException(
                                                "ce membre n'est pas dans l'équipe ; relis l'outil"
                                                        + " equipe."));
        assignments.assign(dossierId, member.userId());
        return done(
                "Dossier confié à " + name(member) + ". Le client n'a pas été prévenu.",
                dossierId,
                dossierLink(dossierId, null));
    }

    private static String name(TeamMemberResponse member) {
        return member.name() == null || member.name().isBlank() ? "Membre" : member.name();
    }

    private Map<String, Object> task(Map<String, Object> in) {
        TaskCreateRequest r = new TaskCreateRequest();
        r.setTitle(required(in, "titre", 500));
        r.setDescription(limited(in, "description", 10_000));
        r.setDueDate(date(in, "echeance"));
        r.setPriority(TaskPriority.MEDIUM);
        r.setAssignedTo(CurrentUser.id().orElse(null));
        if (in.get("dossier_id") != null) {
            r.setDossierId(dossierId(in));
        }
        Long id = tasks.create(r).getId();
        return done("Tâche créée.", id, r.getDossierId() == null ? "/pro/tasks" : dossierLink(r.getDossierId(), null));
    }

    private Map<String, Object> appointment(Map<String, Object> in) {
        Long dossierId = dossierId(in);
        LocalDateTime start = date(in, "debut");
        if (start == null) {
            throw new IllegalArgumentException("le début manque (AAAA-MM-JJ HH:mm).");
        }
        if (start.isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("ce moment est déjà passé.");
        }
        LocalDateTime end = date(in, "fin");
        if (end == null) {
            end = start.plusHours(1);
        }
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("la fin doit suivre le début.");
        }
        AppointmentCreateRequest r = new AppointmentCreateRequest();
        r.setDossierId(dossierId);
        r.setStartTime(start);
        r.setEndTime(end);
        r.setLocation(limited(in, "lieu", 500));
        r.setNotes(limited(in, "notes", 10_000));
        r.setAssignedTo(CurrentUser.id().orElse(null));
        r.setStatus(AppointmentStatus.SCHEDULED);
        // Une liste de canaux vide vaudrait « canaux par défaut » : les rappels au client se
        // coupent en marquant le premier comme fait et sans relance (MINIMAL).
        r.setReminderStrategy(ReminderStrategy.MINIMAL);
        AppointmentResponse created = appointments.create(r);
        appointmentRows
                .findById(created.getId())
                .ifPresent(
                        a -> {
                            a.setReminderSent(true);
                            appointmentRows.save(a);
                        });
        Map<String, Object> done =
                done(
                        "Rendez-vous créé. Le client n'a pas été prévenu.",
                        created.getId(),
                        dossierLink(dossierId, "rendezvous"));
        if (created.getWarnings() != null && !created.getWarnings().isEmpty()) {
            done.put("attention", "Un autre rendez-vous occupe déjà ce créneau.");
        }
        return done;
    }

    private Map<String, Object> note(String orgId, Map<String, Object> in, String assistant) {
        Long dossierId = dossierId(in);
        Object id =
                leads.addNote(orgId, assistant, dossierId, AssistantTools.text(in, "texte"))
                        .get("id");
        return done("Note ajoutée.", id, dossierLink(dossierId, "activite"));
    }

    private Map<String, Object> lead(String orgId, Map<String, Object> in, String assistant) {
        PublicApiLeadService.Answer answer =
                leads.createLeadByMember(
                        orgId,
                        assistant,
                        new PublicApiLeadService.LeadRequest(
                                AssistantTools.text(in, "nom"),
                                AssistantTools.text(in, "telephone"),
                                AssistantTools.text(in, "email"),
                                assistant,
                                null,
                                AssistantTools.text(in, "projet"),
                                null));
        Long id = ((Number) answer.body().get("dossierId")).longValue();
        return done(
                answer.status() == 201
                        ? "Lead créé. Aucun message ne lui a été envoyé."
                        : "Ce contact a déjà un dossier ouvert : la demande y a été ajoutée.",
                id,
                dossierLink(id, null));
    }

    private static Map<String, Object> done(String message, Object id, String link) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("resultat", message);
        m.put("id", id);
        m.put("lien", link);
        return m;
    }

    private static String dossierLink(Long id, String tab) {
        return "/pro/dossiers/" + id + (tab == null ? "" : "?onglet=" + tab);
    }

    /** Dossier que le membre peut ouvrir ; sinon « introuvable ». */
    private Long dossierId(Map<String, Object> in) {
        Object v = in.get("dossier_id");
        long id;
        try {
            id = v instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("identifiant du dossier manquant ou illisible.");
        }
        return dossiers.getById(id).getId();
    }

    private static String required(Map<String, Object> in, String key, int max) {
        String v = limited(in, key, max);
        if (v == null) {
            throw new IllegalArgumentException("« " + key + " » manque.");
        }
        return v;
    }

    private static String limited(Map<String, Object> in, String key, int max) {
        String v = AssistantTools.text(in, key);
        if (v != null && v.length() > max) {
            throw new IllegalArgumentException("« " + key + " » dépasse " + max + " caractères.");
        }
        return v;
    }

    private static LocalDateTime date(Map<String, Object> in, String key) {
        String v = AssistantTools.text(in, key);
        if (v == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(
                    v.replace('T', ' ').substring(0, Math.min(16, v.length())), INPUT);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(
                    "date attendue au format AAAA-MM-JJ HH:mm : " + key + ".");
        }
    }

    private String hash(Map<String, Object> input) {
        try {
            byte[] text = json.writeValueAsString(new TreeMap<>(input)).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text));
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static McpTool writing(
            String name,
            String title,
            String description,
            OAuthScope scope,
            Map<String, Object> properties,
            String... required) {
        return new McpTool(
                name,
                title,
                description,
                Map.of("type", "object", "properties", properties, "required", List.of(required)),
                scope,
                false);
    }

    /** Triplets nom, type, description. */
    private static Map<String, Object> properties(String... parts) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < parts.length; i += 3) {
            m.put(parts[i], Map.of("type", parts[i + 1], "description", parts[i + 2]));
        }
        return m;
    }
}
