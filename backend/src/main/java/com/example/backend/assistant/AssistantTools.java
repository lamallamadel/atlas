package com.example.backend.assistant;

import com.example.backend.agenda.AgendaService;
import com.example.backend.ai.AiField;
import com.example.backend.ai.AiFieldFilter;
import com.example.backend.ai.AiSettings;
import com.example.backend.assistant.AssistantBrainClient.Tool;
import com.example.backend.dto.ActivityResponse;
import com.example.backend.dto.AnnonceResponse;
import com.example.backend.dto.AppointmentResponse;
import com.example.backend.dto.DossierResponse;
import com.example.backend.dto.KpiReportResponse;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.security.AccessPolicy;
import com.example.backend.service.ActivityService;
import com.example.backend.service.AnnonceService;
import com.example.backend.service.AppointmentService;
import com.example.backend.service.DossierService;
import com.example.backend.service.ReportingService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/**
 * Outils en lecture de l'assistant. Chacun appelle le service qu'utilise l'écran, dans la requête
 * de l'utilisateur : filtre d'agence, « mes dossiers » et droits du rôle s'appliquent comme à
 * l'écran. Ce qui est introuvable ou hors des droits revient comme une erreur lisible par le
 * modèle, sans détail. Ni téléphone ni e-mail de client ne sortent d'ici.
 */
@Component
public class AssistantTools {

    private static final Logger log = LoggerFactory.getLogger(AssistantTools.class);
    private static final int MAX_LIMIT = 20;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    static final Map<String, String> LABELS =
            Map.of(
                    "chercher_dossiers", "vos dossiers",
                    "lire_dossier", "un dossier",
                    "chercher_biens", "les annonces",
                    "agenda", "l’agenda",
                    "chiffres_agence", "les chiffres de l’agence",
                    "mes_relances", "vos relances",
                    "biens_pour_client", "les biens correspondants");

    private static final Map<DossierStatus, String> DOSSIER_STATUS =
            Map.of(
                    DossierStatus.NEW, "Nouveau",
                    DossierStatus.QUALIFYING, "En qualification",
                    DossierStatus.QUALIFIED, "Qualifié",
                    DossierStatus.APPOINTMENT, "Rendez-vous",
                    DossierStatus.WON, "Gagné",
                    DossierStatus.LOST, "Perdu");

    private final DossierService dossiers;
    private final AnnonceService annonces;
    private final AppointmentService appointments;
    private final AgendaService agenda;
    private final ActivityService activities;
    private final ReportingService reporting;
    private final AssistantWorkQueries work;
    private final com.example.backend.service.DossierMatchingService matching;
    private final AiSettings ai;

    public AssistantTools(
            DossierService dossiers,
            AnnonceService annonces,
            AppointmentService appointments,
            AgendaService agenda,
            ActivityService activities,
            ReportingService reporting,
            AssistantWorkQueries work,
            com.example.backend.service.DossierMatchingService matching,
            AiSettings ai) {
        this.dossiers = dossiers;
        this.annonces = annonces;
        this.appointments = appointments;
        this.agenda = agenda;
        this.activities = activities;
        this.reporting = reporting;
        this.work = work;
        this.matching = matching;
        this.ai = ai;
    }

    /**
     * Outils permis à l'utilisateur connecté : les chiffres de l'agence pour manager et
     * administrateur. Un outil dont l'agence a coupé le champ n'est pas offert.
     */
    public List<Tool> available() {
        Set<AiField> off = ai.fieldsOff();
        return all().stream().filter(t -> AiFieldFilter.offers(t.name(), off)).toList();
    }

    private List<Tool> all() {
        List<Tool> tools = new ArrayList<>();
        tools.add(
                tool(
                        "chercher_dossiers",
                        "Cherche des dossiers (clients) de l'agence visibles par l'utilisateur, les plus récemment modifiés d'abord.",
                        Map.of(
                                "texte", str("Nom du client, ou une partie (facultatif)"),
                                "statut",
                                        Map.of(
                                                "type", "string",
                                                "enum",
                                                        List.of(
                                                                "NEW",
                                                                "QUALIFYING",
                                                                "QUALIFIED",
                                                                "APPOINTMENT",
                                                                "WON",
                                                                "LOST"),
                                                "description", "Statut (facultatif)"),
                                "mes_dossiers",
                                        Map.of(
                                                "type", "boolean",
                                                "description",
                                                        "Seulement les dossiers confiés à l'utilisateur"),
                                "limite", num("Nombre de résultats, 10 par défaut, 20 au plus"))));
        tools.add(
                tool(
                        "lire_dossier",
                        "Lit un dossier : statut, projet, notes, dernières activités et rendez-vous.",
                        Map.of("id", num("Identifiant du dossier"))));
        tools.add(
                tool(
                        "chercher_biens",
                        "Cherche des annonces (biens) de l'agence.",
                        Map.of(
                                "texte", str("Mots du titre, quartier ou référence (facultatif)"),
                                "ville", str("Ville (facultatif)"),
                                "statut",
                                        Map.of(
                                                "type", "string",
                                                "enum",
                                                        List.of(
                                                                "DRAFT",
                                                                "PUBLISHED",
                                                                "SUSPENDED",
                                                                "ARCHIVED"),
                                                "description", "Statut (facultatif)"),
                                "prix_max", num("Prix maximum en MAD (facultatif)"),
                                "limite", num("Nombre de résultats, 10 par défaut, 20 au plus"))));
        tools.add(
                tool(
                        "agenda",
                        "Rendez-vous et visites entre deux dates (incluses).",
                        Map.of(
                                "du", str("Premier jour, AAAA-MM-JJ"),
                                "au", str("Dernier jour, AAAA-MM-JJ"),
                                "mes_rendez_vous",
                                        Map.of(
                                                "type", "boolean",
                                                "description",
                                                        "Seulement ceux de l'utilisateur (vrai par défaut). Les autres agendas se lisent « occupé », sans client"))));
        tools.add(
                tool(
                        "mes_relances",
                        "Dossiers ouverts de l'utilisateur sans activité depuis quelques jours, les plus anciens d'abord.",
                        Map.of(
                                "jours", num("Jours sans activité, 3 par défaut"),
                                "limite", num("Nombre de résultats, 10 par défaut, 20 au plus"))));
        tools.add(
                tool(
                        "biens_pour_client",
                        "Annonces de l'agence qui correspondent au projet d'un dossier, avec ce qui correspond et ce qui manque.",
                        Map.of(
                                "dossier_id", num("Identifiant du dossier"),
                                "limite", num("Nombre de biens, 5 par défaut, 10 au plus"))));
        if (AccessPolicy.isManagerOrAdmin()) {
            tools.add(
                    tool(
                            "chiffres_agence",
                            "Chiffres de l'agence sur une période : dossiers reçus par étape actuelle, délai de première réponse, rendez-vous honorés, délai moyen d'un gain.",
                            Map.of(
                                    "du", str("Premier jour, AAAA-MM-JJ"),
                                    "au", str("Dernier jour, AAAA-MM-JJ"))));
        }
        return tools;
    }

    /**
     * Exécute un outil. Seul point de sortie des données lues par une IA (Atlas IA, Claude,
     * ChatGPT) : les champs coupés par l'agence en sont retirés ici.
     */
    public Object run(String name, Map<String, Object> input) {
        return AiFieldFilter.keep(read(name, input), ai.fieldsOff());
    }

    Object read(String name, Map<String, Object> input) {
        Map<String, Object> in = input != null ? input : Map.of();
        if (available().stream().noneMatch(t -> t.name().equals(name))) {
            return error("Outil non disponible pour cet utilisateur.");
        }
        try {
            return switch (name) {
                case "chercher_dossiers" -> searchDossiers(in);
                case "lire_dossier" -> readDossier(in);
                case "chercher_biens" -> searchListings(in);
                case "agenda" -> agenda(in);
                case "chiffres_agence" -> figures(in);
                case "mes_relances" -> followUps(in);
                case "biens_pour_client" -> matchesFor(in);
                default -> error("Outil inconnu.");
            };
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        } catch (RuntimeException e) {
            // Introuvable, hors des droits ou hors de « mes dossiers » : même réponse, sans détail.
            log.debug("Outil {} : {}", name, e.toString());
            return error("Introuvable, ou hors de vos droits.");
        }
    }

    private Object searchDossiers(Map<String, Object> in) {
        DossierStatus status = enumOf(DossierStatus.class, text(in, "statut"));
        String assignee = Boolean.TRUE.equals(in.get("mes_dossiers")) ? "me" : null;
        var page =
                dossiers.list(
                        status,
                        null,
                        null,
                        null,
                        text(in, "texte"),
                        assignee,
                        PageRequest.of(0, limit(in), Sort.by(Sort.Direction.DESC, "updatedAt")));
        return Map.of(
                "total", page.getTotalElements(),
                "dossiers", page.getContent().stream().map(this::dossierLine).toList());
    }

    private Map<String, Object> dossierLine(DossierResponse d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("client", d.getLeadName());
        m.put("statut", DOSSIER_STATUS.getOrDefault(d.getStatus(), String.valueOf(d.getStatus())));
        m.put("agent", d.getAssignedToName() != null ? d.getAssignedToName() : "à attribuer");
        m.put("bien", d.getAnnonceTitle());
        m.put("mis_a_jour", when(d.getUpdatedAt()));
        m.put("lien", "/pro/dossiers/" + d.getId());
        m.values().removeIf(Objects::isNull);
        return m;
    }

    private Object followUps(Map<String, Object> in) {
        int days =
                in.get("jours") instanceof Number n ? Math.max(1, Math.min(60, n.intValue())) : 3;
        String user =
                CurrentUser.id()
                        .orElseThrow(() -> new IllegalArgumentException("Utilisateur inconnu."));
        var page =
                work.waitingForFollowUp(
                        user,
                        AssistantToday.OPEN,
                        LocalDateTime.now().minusDays(days),
                        PageRequest.of(0, limit(in)));
        return Map.of(
                "total",
                page.getTotalElements(),
                "dossiers",
                page.getContent().stream()
                        .map(
                                d -> {
                                    Map<String, Object> m = new LinkedHashMap<>();
                                    m.put("id", d.getId());
                                    m.put("client", d.getLeadName());
                                    m.put(
                                            "statut",
                                            DOSSIER_STATUS.getOrDefault(
                                                    d.getStatus(), String.valueOf(d.getStatus())));
                                    m.put("derniere_activite", when(work.lastActivity(d.getId())));
                                    m.put("cree_le", when(d.getCreatedAt()));
                                    m.put("lien", "/pro/dossiers/" + d.getId());
                                    m.values().removeIf(Objects::isNull);
                                    return m;
                                })
                        .toList());
    }

    private Object matchesFor(Map<String, Object> in) {
        long id = longOf(in, "dossier_id");
        dossiers.getById(id);
        int n = in.get("limite") instanceof Number x ? Math.max(1, Math.min(10, x.intValue())) : 5;
        var found =
                matching.findMatches(
                        id, com.example.backend.service.DossierMatchingService.Scope.ALL, n);
        if (found.isEmpty()) {
            return error(
                    "Pas de recherche possible : le projet du client n'est pas décrit, ou le moteur de"
                            + " correspondance ne répond pas.");
        }
        return Map.of(
                "biens",
                found.get().matches().stream()
                        .map(
                                m -> {
                                    Map<String, Object> b = new LinkedHashMap<>();
                                    b.put("id", m.annonceId());
                                    b.put("titre", m.title());
                                    b.put("ville", m.city());
                                    b.put("prix", money(m.price()));
                                    b.put("surface_m2", m.surface());
                                    b.put("score", m.score());
                                    b.put("correspond", m.reasons());
                                    b.put("a_verifier", m.alerts());
                                    b.put("lien", "/pro/annonces/" + m.annonceId());
                                    b.values().removeIf(Objects::isNull);
                                    return b;
                                })
                        .toList());
    }

    private Object readDossier(Map<String, Object> in) {
        long id = longOf(in, "id");
        DossierResponse d = dossiers.getById(id);
        Map<String, Object> m = new LinkedHashMap<>(dossierLine(d));
        m.put("cree_le", when(d.getCreatedAt()));
        m.put("projet", dossiers.findEntityById(id).getSearchCriteria());
        if (d.getNotes() != null) {
            m.put("notes", cut(d.getNotes(), 1500));
        }
        if (d.getLossReason() != null) {
            m.put("raison_perte", d.getLossReason());
        }
        m.put(
                "activites",
                activities
                        .list(
                                id,
                                null,
                                null,
                                null,
                                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt")))
                        .getContent()
                        .stream()
                        .map(this::activityLine)
                        .toList());
        m.put(
                "rendez_vous",
                appointments
                        .listByDossier(
                                id,
                                null,
                                null,
                                null,
                                null,
                                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "startTime")))
                        .getContent()
                        .stream()
                        .map(this::appointmentLine)
                        .toList());
        // Pour proposer_statut : les seuls passages permis depuis le statut actuel.
        m.put(
                "passages_possibles",
                dossiers.transitions(id).transitions().stream()
                        .map(
                                o -> {
                                    Map<String, Object> t = new LinkedHashMap<>();
                                    t.put("statut_code", o.statusCode());
                                    t.put("libelle", o.label());
                                    if (o.reasons() != null && !o.reasons().isEmpty()) {
                                        t.put(
                                                "raisons",
                                                o.reasons().stream()
                                                        .map(r -> r.code() + " : " + r.label())
                                                        .toList());
                                    }
                                    if (o.needsApproval()) {
                                        t.put("validation_manager", true);
                                    }
                                    return t;
                                })
                        .toList());
        m.values().removeIf(Objects::isNull);
        return m;
    }

    private Map<String, Object> activityLine(ActivityResponse a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", when(a.getCreatedAt()));
        m.put("type", String.valueOf(a.getType()));
        m.put("auteur", a.getCreatedByName());
        m.put("texte", cut(a.getContent(), 400));
        m.values().removeIf(Objects::isNull);
        return m;
    }

    private Object searchListings(Map<String, Object> in) {
        AnnonceStatus status = enumOf(AnnonceStatus.class, text(in, "statut"));
        BigDecimal max =
                in.get("prix_max") instanceof Number n ? BigDecimal.valueOf(n.doubleValue()) : null;
        var page =
                annonces.list(
                        status,
                        text(in, "texte"),
                        text(in, "ville"),
                        null,
                        null,
                        null,
                        null,
                        max,
                        false,
                        PageRequest.of(0, limit(in), Sort.by(Sort.Direction.DESC, "updatedAt")));
        return Map.of(
                "total", page.getTotalElements(),
                "biens", page.getContent().stream().map(this::listingLine).toList());
    }

    private Map<String, Object> listingLine(AnnonceResponse a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.getId());
        m.put("titre", a.getTitle());
        m.put("ville", a.getCity());
        m.put("categorie", a.getCategory());
        m.put("transaction", a.getType() != null ? a.getType().name() : null);
        m.put("prix", money(a.getPrice()));
        m.put("surface_m2", a.getSurface());
        m.put("pieces", a.getRooms());
        m.put("statut", a.getStatus() != null ? a.getStatus().name() : null);
        m.put("a_verifier", a.isToCheck() ? Boolean.TRUE : null);
        m.put("lien", "/pro/annonces/" + a.getId());
        m.values().removeIf(Objects::isNull);
        return m;
    }

    private Object agenda(Map<String, Object> in) {
        LocalDate from = date(in, "du");
        LocalDate to = date(in, "au");
        if (to.isBefore(from) || to.isAfter(from.plusDays(62))) {
            throw new IllegalArgumentException("Période invalide : 62 jours au plus, du avant au.");
        }
        String mine =
                Boolean.FALSE.equals(in.get("mes_rendez_vous"))
                        ? null
                        : CurrentUser.id().orElse(null);
        var page =
                appointments.listByDossier(
                        null,
                        from.atStartOfDay(),
                        to.plusDays(1).atStartOfDay(),
                        mine,
                        null,
                        PageRequest.of(0, 50, Sort.by(Sort.Direction.ASC, "startTime")));
        // Créneaux pris : les siens hors client, et ceux des collègues si demandés.
        List<Map<String, Object>> taken =
                agenda.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()).stream()
                        .filter(e -> e.appointment() == null)
                        .filter(e -> mine == null || mine.equals(e.userId()))
                        .limit(100)
                        .map(this::takenLine)
                        .toList();
        return Map.of(
                "total", page.getTotalElements(),
                "rendez_vous", page.getContent().stream().map(this::appointmentLine).toList(),
                "creneaux_occupes", taken);
    }

    private Map<String, Object> takenLine(AgendaService.Entry e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("debut", when(e.startTime()));
        m.put("fin", when(e.endTime()));
        m.put("membre", e.userName());
        m.put("titre", takenTitle(e));
        m.values().removeIf(Objects::isNull);
        return m;
    }

    /** Le titre d'une réunion d'équipe ne part pas au modèle : on dit seulement ce qui occupe. */
    private static String takenTitle(AgendaService.Entry e) {
        return switch (e.kind()) {
            case AgendaService.MEETING -> "Réunion";
            case AgendaService.ABSENCE -> "Absent";
            default -> e.title();
        };
    }

    private Map<String, Object> appointmentLine(AppointmentResponse a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("debut", when(a.getStartTime()));
        m.put("fin", when(a.getEndTime()));
        m.put("client", a.getLeadName());
        m.put("lieu", a.getLocation());
        m.put("statut", a.getStatus() != null ? a.getStatus().name() : null);
        m.put("agent", a.getAssignedToName());
        m.put("lien", a.getDossierId() != null ? "/pro/dossiers/" + a.getDossierId() : null);
        m.values().removeIf(Objects::isNull);
        return m;
    }

    private Object figures(Map<String, Object> in) {
        LocalDate from = date(in, "du");
        LocalDate to = date(in, "au");
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("Période invalide.");
        }
        String org = TenantContext.getOrgId();
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        KpiReportResponse kpi = reporting.generateKpiReport(start, end, org);
        Object funnel = reporting.generateAnalyticsData(start, end, org).get("conversionFunnel");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("periode", from + " au " + to);
        m.put("dossiers_par_etape_actuelle", funnel);
        m.put("premiere_reponse_heures", kpi.getAverageResponseTimeHours());
        m.put("rendez_vous_honores_pourcent", kpi.getAppointmentShowRate());
        m.put("delai_moyen_gain_jours", kpi.getPipelineVelocityDays());
        m.put("note", "Une valeur absente n'a pas pu être mesurée ; pas de taux sous 5 dossiers.");
        m.values().removeIf(Objects::isNull);
        return m;
    }

    // ------------------------------------------------------------------ aides

    static Tool tool(String name, String description, Map<String, Object> properties) {
        return new Tool(name, description, Map.of("type", "object", "properties", properties));
    }

    static Map<String, Object> str(String d) {
        return Map.of("type", "string", "description", d);
    }

    static Map<String, Object> num(String d) {
        return Map.of("type", "integer", "description", d);
    }

    private static Map<String, Object> error(String message) {
        return Map.of("erreur", message);
    }

    public static String text(Map<String, Object> in, String key) {
        Object v = in.get(key);
        return v == null || v.toString().isBlank() ? null : v.toString().trim();
    }

    private static int limit(Map<String, Object> in) {
        return in.get("limite") instanceof Number n
                ? Math.max(1, Math.min(MAX_LIMIT, n.intValue()))
                : 10;
    }

    private static long longOf(Map<String, Object> in, String key) {
        Object v = in.get(key);
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Identifiant manquant ou illisible.");
        }
    }

    private static LocalDate date(Map<String, Object> in, String key) {
        try {
            return LocalDate.parse(String.valueOf(in.get(key)).trim());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Date attendue au format AAAA-MM-JJ : " + key + ".");
        }
    }

    private static <E extends Enum<E>> E enumOf(Class<E> type, String value) {
        if (value == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Statut inconnu : " + value + ".");
        }
    }

    private static String when(LocalDateTime t) {
        return t == null ? null : t.format(WHEN);
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max) + "…";
    }

    private static String money(BigDecimal price) {
        if (price == null) {
            return null;
        }
        NumberFormat f = NumberFormat.getIntegerInstance(Locale.FRANCE);
        return f.format(price).replace('\u202f', ' ').replace('\u00a0', ' ') + " MAD";
    }
}
