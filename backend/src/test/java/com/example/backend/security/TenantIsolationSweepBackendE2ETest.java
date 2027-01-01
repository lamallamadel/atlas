package com.example.backend.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.ActivityVisibility;
import com.example.backend.entity.enums.TaskPriority;
import com.example.backend.entity.enums.TaskStatus;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.TaskRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Balayage d'isolation entre agences (lot T2) : des objets marqués sont créés dans l'agence A, puis
 * chaque route {@code GET} de l'API est appelée par un administrateur de l'agence B avec les
 * identifiants de ces objets. Aucune réponse ne doit contenir la marque de A. Les routes sont lues
 * dans Spring : une route ajoutée demain est balayée sans toucher à ce test.
 */
@BackendE2ETest
class TenantIsolationSweepBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG_A = "ISO-A";
    private static final String ORG_B = "ISO-B";
    private static final String MARK = "ISOLATIONA7Q9";
    private static final Pattern VAR = Pattern.compile("\\{[^}]+}");

    /** Routes publiques par conception (portail, flux, pages publiques) ou sans lien aux objets. */
    private static final List<String> PUBLIC_PREFIXES =
            List.of(
                    "/api/v1/portal/",
                    "/api/public/",
                    "/api/v1/public/",
                    "/api/webhooks/",
                    "/api/v1/webhooks/",
                    "/actuator",
                    "/error",
                    "/v3/api-docs",
                    "/swagger");

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private TaskRepository tasks;
    @Autowired private ActivityRepository activities;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    private List<Long> seedAgencyA() {
        List<Long> ids = new ArrayList<>();
        Annonce annonce =
                data.annonceBuilder()
                        .withOrgId(ORG_A)
                        .withTitle("Annonce " + MARK)
                        .withDescription("Description " + MARK)
                        .persist();
        ids.add(annonce.getId());
        Dossier dossier =
                data.dossierBuilder()
                        .withOrgId(ORG_A)
                        .withAnnonceId(annonce.getId())
                        .withLeadName("Client " + MARK)
                        .withNotes("Notes " + MARK)
                        .persist();
        ids.add(dossier.getId());
        ids.add(
                data.partiePrenanteBuilder()
                        .withOrgId(ORG_A)
                        .withDossier(dossier)
                        .withName("Partie", MARK)
                        .persist()
                        .getId());
        ids.add(
                data.messageBuilder()
                        .withOrgId(ORG_A)
                        .withDossier(dossier)
                        .withContent("Message " + MARK)
                        .persist()
                        .getId());
        ids.add(
                data.appointmentBuilder()
                        .withOrgId(ORG_A)
                        .withDossier(dossier)
                        .withLocation("Lieu " + MARK)
                        .withNotes("Rdv " + MARK)
                        .withTimeRange(
                                LocalDateTime.now().plusDays(1),
                                LocalDateTime.now().plusDays(1).plusHours(1))
                        .persist()
                        .getId());
        ids.add(
                data.notificationBuilder()
                        .withOrgId(ORG_A)
                        .withDossier(dossier)
                        .withSubject("Notification " + MARK)
                        .persist()
                        .getId());
        ids.add(data.consentementBuilder().withOrgId(ORG_A).withDossier(dossier).persist().getId());

        TaskEntity task = new TaskEntity();
        task.setOrgId(ORG_A);
        task.setDossierId(dossier.getId());
        task.setTitle("Tâche " + MARK);
        task.setDescription("Tâche " + MARK);
        task.setPriority(TaskPriority.MEDIUM);
        task.setStatus(TaskStatus.TODO);
        ids.add(tasks.save(task).getId());

        ActivityEntity activity = new ActivityEntity();
        activity.setOrgId(ORG_A);
        activity.setDossier(dossier);
        activity.setType(ActivityType.NOTE);
        activity.setVisibility(ActivityVisibility.INTERNAL);
        activity.setContent("Note " + MARK);
        ids.add(activities.save(activity).getId());

        entityManager.flush();
        ids.add(seedValuation(annonce));
        ids.add(seedRequestValuation());
        ids.addAll(seedUnfilteredTables(dossier, annonce, ids.get(4)).values());
        entityManager.clear();
        return ids;
    }

    /**
     * SF-33, lot 4 : une estimation marquée de l'agence A, sur son annonce, avec des chiffres, un
     * argumentaire et un avis de valeur sorti en PDF.
     */
    private Long seedValuation(Annonce annonce) {
        jdbc.update(
                "INSERT INTO valuation (org_id, annonce_id, transaction_kind, city, district,"
                        + " surface, scope, comparables_count, low, median, high, price_per_m2,"
                        + " reliability, rules_version, pitch, created_by_name)"
                        + " VALUES (?, ?, 'SALE', ?, ?, 80, 'DISTRICT', 5, 900000, 1000000,"
                        + " 1100000, 12500, 'MEDIUM', 1, ?, ?)",
                ORG_A,
                annonce.getId(),
                "Ville " + MARK,
                "Quartier " + MARK,
                "Argumentaire " + MARK,
                "Agent " + MARK);
        Long id =
                jdbc.queryForObject(
                        "SELECT id FROM valuation WHERE org_id = ? AND annonce_id = ?",
                        Long.class,
                        ORG_A,
                        annonce.getId());
        jdbc.update(
                "INSERT INTO valuation_pdf (org_id, valuation_id, created_by_name)"
                        + " VALUES (?, ?, ?)",
                ORG_A,
                id,
                "Agent " + MARK);
        return id;
    }

    /**
     * SF-33, lot 4.3 : une estimation marquée de l'agence A sur le bien d'une demande de mandat,
     * donc sans annonce. La demande a disparu ; l'estimation reste à A, et à A seulement.
     */
    private Long seedRequestValuation() {
        jdbc.update(
                "INSERT INTO valuation (org_id, subject_kind, transaction_kind, city, district,"
                        + " surface, scope, comparables_count, low, median, high, price_per_m2,"
                        + " reliability, rules_version, pitch, created_by_name)"
                        + " VALUES (?, 'MANDATE_REQUEST', 'SALE', ?, ?, 80, 'DISTRICT', 5, 900000,"
                        + " 1000000, 1100000, 12500, 'MEDIUM', 1, ?, ?)",
                ORG_A,
                "Ville " + MARK,
                "Quartier " + MARK,
                "Argumentaire " + MARK,
                "Agent " + MARK);
        return jdbc.queryForObject(
                "SELECT id FROM valuation WHERE org_id = ? AND subject_kind = 'MANDATE_REQUEST'",
                Long.class,
                ORG_A);
    }

    /**
     * Lot T4 : une ligne marquée de l'agence A dans chaque table sans filtre d'agence (voir {@link
     * UnfilteredEntities}) ; les tables du référentiel commun sont laissées de côté. Renvoie l'id
     * de chaque ligne, par table.
     */
    private Map<String, Long> seedUnfilteredTables(
            Dossier dossier, Annonce annonce, Long appointmentId) {
        Map<String, Long> references = new TreeMap<>();
        references.put("dossier_id", dossier.getId());
        references.put("annonce_id", annonce.getId());
        // Créée avec l'annonce : marquée au lieu d'être insérée.
        assertThat(
                        jdbc.update(
                                "UPDATE annonce_analysis SET ai_score_details = ? WHERE annonce_id"
                                        + " = ?",
                                MARK,
                                annonce.getId()))
                .isEqualTo(1);
        MarkedRows rows =
                new MarkedRows(jdbc, entityManager, ORG_A, MARK, references)
                        .known("annonce_analysis", annonce.getId())
                        .known("dossier", dossier.getId())
                        .known("annonce", annonce.getId())
                        .known("appointment", appointmentId);
        Map<String, Long> known = Map.copyOf(rows.seeded());
        List<String> failed = new ArrayList<>();
        for (String table :
                rows.tablesOf(
                        UnfilteredEntities.Kind.AGENCY_DATA,
                        UnfilteredEntities.Kind.THROUGH_DOSSIER,
                        UnfilteredEntities.Kind.CLIENT_PORTAL,
                        UnfilteredEntities.Kind.CROSS_ORG,
                        UnfilteredEntities.Kind.PLATFORM,
                        UnfilteredEntities.Kind.KEYED_BY_ORG_OR_USER)) {
            try {
                rows.insert(table, MarkedRows.OVERRIDES.getOrDefault(table, Map.of()));
            } catch (RuntimeException e) {
                failed.add(table + " : " + e.getMessage());
            }
        }
        assertThat(failed).as("tables sans filtre d'agence non garnies").isEmpty();
        Map<String, Long> inserted = new TreeMap<>(rows.seeded());
        inserted.keySet().removeAll(known.keySet());
        return inserted;
    }

    private Set<String> getRoutes() {
        Set<String> routes = new TreeSet<>();
        mappings.getHandlerMethods()
                .forEach(
                        (info, method) -> {
                            boolean isGet =
                                    info.getMethodsCondition().getMethods().isEmpty()
                                            || info.getMethodsCondition()
                                                    .getMethods()
                                                    .contains(RequestMethod.GET);
                            if (!isGet) {
                                return;
                            }
                            for (String path : info.getPatternValues()) {
                                if (path.startsWith("/api")
                                        && PUBLIC_PREFIXES.stream().noneMatch(path::startsWith)) {
                                    routes.add(path);
                                }
                            }
                        });
        return routes;
    }

    /** Routes d'écriture, avec leur verbe, hors routes publiques et webhooks. */
    private Map<String, RequestMethod> writeRoutes() {
        Map<String, RequestMethod> routes = new TreeMap<>();
        mappings.getHandlerMethods()
                .forEach(
                        (info, method) -> {
                            for (RequestMethod verb : info.getMethodsCondition().getMethods()) {
                                if (verb == RequestMethod.GET
                                        || verb == RequestMethod.HEAD
                                        || verb == RequestMethod.OPTIONS) {
                                    continue;
                                }
                                for (String path : info.getPatternValues()) {
                                    if (path.startsWith("/api")
                                            && VAR.matcher(path).find()
                                            && PUBLIC_PREFIXES.stream()
                                                    .noneMatch(path::startsWith)) {
                                        routes.put(verb + " " + path, verb);
                                    }
                                }
                            }
                        });
        return routes;
    }

    /** Toutes les lignes de l'agence A, table par table, pour comparer avant et après. */
    private Map<String, String> snapshotOfAgencyA() {
        settle();
        Map<String, String> snapshot = new TreeMap<>();
        List<String> tables =
                jdbc.queryForList(
                        "SELECT DISTINCT LOWER(table_name) FROM information_schema.columns WHERE"
                                + " LOWER(column_name) = 'org_id' AND LOWER(table_schema) ="
                                + " 'public'",
                        String.class);
        // Tables sans agence rattachées au dossier (lead_activity…) : lignes des dossiers de A.
        List<String> byDossier =
                jdbc.queryForList(
                        "SELECT DISTINCT LOWER(table_name) FROM information_schema.columns c WHERE"
                                + " LOWER(column_name) = 'dossier_id' AND LOWER(table_schema) ="
                                + " 'public' AND NOT EXISTS (SELECT 1 FROM"
                                + " information_schema.columns o WHERE o.table_name = c.table_name"
                                + " AND o.table_schema = c.table_schema AND LOWER(o.column_name) ="
                                + " 'org_id')",
                        String.class);
        for (String table : tables) {
            snapshot(snapshot, table, "SELECT * FROM " + table + " WHERE org_id = ?");
        }
        for (String table : byDossier) {
            snapshot(
                    snapshot,
                    table,
                    "SELECT * FROM "
                            + table
                            + " WHERE dossier_id IN (SELECT id FROM dossier WHERE org_id = ?)");
        }
        return snapshot;
    }

    private void snapshot(Map<String, String> snapshot, String table, String sql) {
        {
            // getString : un JSON ou un CLOB se compare par son texte, pas par son objet Java.
            String rows =
                    jdbc
                            .query(
                                    sql,
                                    (rs, n) -> {
                                        StringBuilder row = new StringBuilder();
                                        int cols = rs.getMetaData().getColumnCount();
                                        for (int c = 1; c <= cols; c++) {
                                            row.append(rs.getMetaData().getColumnLabel(c))
                                                    .append('=')
                                                    .append(rs.getString(c))
                                                    .append(';');
                                        }
                                        return row.toString();
                                    },
                                    ORG_A)
                            .stream()
                            .sorted()
                            .toList()
                            .toString();
            if (!"[]".equals(rows)) {
                snapshot.put(table, rows);
            }
        }
    }

    @Test
    void anotherAgencyNeverChangesAgencyAData() throws Exception {
        List<Long> ids = seedAgencyA();
        Map<String, String> before = snapshotOfAgencyA();
        assertThat(before)
                .as("données de A visibles par le contrôle, tables sans filtre comprises")
                .containsKeys("dossier", "lead_activity", "api_usage", "webhook_delivery");

        List<String> changedBy = new ArrayList<>();
        for (Map.Entry<String, RequestMethod> route : writeRoutes().entrySet()) {
            String pattern = route.getKey().substring(route.getKey().indexOf(' ') + 1);
            for (Long id : ids) {
                mockMvc.perform(
                                request(
                                                HttpMethod.valueOf(route.getValue().name()),
                                                fill(pattern, id))
                                        .header("X-Org-Id", ORG_B)
                                        .with(asUser(ORG_B, "iso-admin", "ADMIN"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{}"))
                        .andReturn();
            }
            Map<String, String> after = snapshotOfAgencyA();
            if (!after.equals(before)) {
                changedBy.add(route.getKey() + " → tables " + changedTables(before, after));
                before = after;
            }
        }
        assertThat(changedBy)
                .as("routes par lesquelles l'agence B modifie des données de A")
                .isEmpty();
    }

    /**
     * Écrit ce que les requêtes ont laissé en attente. Une requête refusée en cours de route peut
     * laisser la session partagée inutilisable : elle est alors vidée (ce qui n'était pas écrit ne
     * l'est pas).
     */
    private void settle() {
        try {
            entityManager.flush();
        } catch (RuntimeException poisoned) {
            // rien à écrire de fiable
        }
        entityManager.clear();
    }

    private static List<String> changedTables(
            Map<String, String> before, Map<String, String> after) {
        Set<String> all = new TreeSet<>(before.keySet());
        all.addAll(after.keySet());
        return all.stream()
                .filter(t -> !java.util.Objects.equals(before.get(t), after.get(t)))
                .toList();
    }

    private static String fill(String route, Long id) {
        Matcher m = VAR.matcher(route);
        return m.replaceAll(String.valueOf(id));
    }

    private MvcResult call(String path, String org, String role) throws Exception {
        return mockMvc.perform(
                        get(path).header("X-Org-Id", org).with(asUser(org, "iso-" + role, role)))
                .andReturn();
    }

    @Test
    void anotherAgencyNeverReadsAgencyAData() throws Exception {
        List<Long> ids = seedAgencyA();
        Set<String> routes = getRoutes();
        assertThat(routes).as("routes GET trouvées").hasSizeGreaterThan(100);

        List<String> leaks = new ArrayList<>();
        int calls = 0;
        for (String route : routes) {
            List<String> paths =
                    VAR.matcher(route).find()
                            ? ids.stream().map(id -> fill(route, id)).toList()
                            : List.of(route);
            for (String path : paths) {
                calls++;
                MvcResult r = call(path, ORG_B, "ADMIN");
                String body = r.getResponse().getContentAsString();
                if (body.contains(MARK)) {
                    leaks.add(route + " (" + path + ", " + r.getResponse().getStatus() + ")");
                }
            }
        }
        assertThat(calls).isGreaterThan(routes.size());
        assertThat(leaks)
                .as("routes qui montrent à l'agence B des données de l'agence A")
                .isEmpty();
    }

    @Test
    void aTokenWithoutAgencyNeverReadsAgencyAData() throws Exception {
        // Compte Keycloak créé sans attribut orgId : son jeton n'a pas de claim org_id. Avec
        // l'en-tête de l'agence A, il ne doit rien lire de A (403 partout où l'agence compte).
        List<Long> ids = seedAgencyA();
        Jwt noOrg =
                Jwt.withTokenValue("no-org")
                        .header("alg", "none")
                        .claim("sub", "iso-no-org")
                        .claim("roles", List.of("ADMIN"))
                        .claim("realm_access", Map.of("roles", List.of("ADMIN")))
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(3600))
                        .build();
        List<String> leaks = new ArrayList<>();
        for (String route : getRoutes()) {
            List<String> paths =
                    VAR.matcher(route).find()
                            ? ids.stream().map(id -> fill(route, id)).toList()
                            : List.of(route);
            for (String path : paths) {
                MvcResult r =
                        mockMvc.perform(
                                        get(path)
                                                .header("X-Org-Id", ORG_A)
                                                .with(
                                                        jwt().jwt(noOrg)
                                                                .authorities(
                                                                        new SimpleGrantedAuthority(
                                                                                "ROLE_ADMIN"))))
                                .andReturn();
                if (r.getResponse().getContentAsString().contains(MARK)) {
                    leaks.add(route + " (" + path + ", " + r.getResponse().getStatus() + ")");
                }
            }
        }
        assertThat(leaks)
                .as("routes qui montrent des données de l'agence A à un jeton sans agence")
                .isEmpty();

        var refused =
                mockMvc.perform(
                                get("/api/v1/dossiers/" + ids.get(1))
                                        .header("X-Org-Id", ORG_A)
                                        .with(
                                                jwt().jwt(noOrg)
                                                        .authorities(
                                                                new SimpleGrantedAuthority(
                                                                        "ROLE_ADMIN"))))
                        .andReturn()
                        .getResponse();
        assertThat(refused.getStatus()).isEqualTo(403);
        // L'interface lit ce code pour expliquer le refus au lieu d'un avis à chaque écran.
        assertThat(refused.getContentType()).startsWith("application/problem+json");
        assertThat(refused.getContentAsString()).contains("\"code\":\"ORG_CLAIM_MISSING\"");
    }

    @Test
    void theSweepSeesTheDataFromInsideAgencyA() throws Exception {
        // Contrôle du balayage : vu de l'agence A, la marque apparaît bien (sinon il ne prouve
        // rien).
        List<Long> ids = seedAgencyA();
        Long dossierId = ids.get(1);
        String body =
                call("/api/v1/dossiers/" + dossierId, ORG_A, "ADMIN")
                        .getResponse()
                        .getContentAsString();
        assertThat(body).contains(MARK);
    }

    @Test
    void privateOwnerOnlyReachesTheOwnerSpace() throws Exception {
        // Un propriétaire particulier (OWNER, organisation personnelle) n'a accès qu'à
        // /api/v1/owner/** : toute autre route de l'API lui répond 401 ou 403.
        List<Long> ids = seedAgencyA();
        List<String> open = new ArrayList<>();
        for (String route : getRoutes()) {
            if (route.startsWith("/api/v1/owner/") || OWNER_ALLOWED.contains(route)) {
                continue;
            }
            String path = VAR.matcher(route).find() ? fill(route, ids.get(1)) : route;
            int status = call(path, "OWN-ISO", "OWNER").getResponse().getStatus();
            if (status != 401 && status != 403) {
                open.add(route + " → " + status);
            }
        }
        assertThat(open).as("routes d'agence ouvertes à un propriétaire particulier").isEmpty();
    }

    @Test
    void routesKeyedByAnAgencyIdRefuseAnotherAgency() throws Exception {
        // Une route qui prend l'identifiant d'agence dans son chemin ne doit servir que l'agence
        // de la requête : un administrateur de B qui y met « ISO-A » est refusé.
        seedAgencyA();
        List<String> open = new ArrayList<>();
        Map<String, RequestMethod> routes = new TreeMap<>();
        mappings.getHandlerMethods()
                .forEach(
                        (info, method) -> {
                            for (String path : info.getPatternValues()) {
                                if (!path.startsWith("/api")
                                        || !path.contains("{orgId}")
                                        || PUBLIC_PREFIXES.stream().anyMatch(path::startsWith)) {
                                    continue;
                                }
                                var verbs = info.getMethodsCondition().getMethods();
                                for (RequestMethod verb :
                                        verbs.isEmpty() ? Set.of(RequestMethod.GET) : verbs) {
                                    routes.put(verb + " " + path, verb);
                                }
                            }
                        });
        assertThat(routes).isNotEmpty();
        for (Map.Entry<String, RequestMethod> route : routes.entrySet()) {
            String pattern = route.getKey().substring(route.getKey().indexOf(' ') + 1);
            String path = VAR.matcher(pattern.replace("{orgId}", ORG_A)).replaceAll("1");
            int status =
                    mockMvc.perform(
                                    request(HttpMethod.valueOf(route.getValue().name()), path)
                                            .header("X-Org-Id", ORG_B)
                                            .with(asUser(ORG_B, "iso-admin", "ADMIN"))
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content("{}"))
                            .andReturn()
                            .getResponse()
                            .getStatus();
            if (status < 400) {
                open.add(route.getKey() + " → " + status);
            }
        }
        settle();
        assertThat(open).as("routes où l'agence B agit au nom de l'agence A").isEmpty();
    }

    @Test
    void platformAdministrationIsClosedToAgencyAdmins() throws Exception {
        // /api/v1/admin/** agit sur toutes les agences : un administrateur d'agence est refusé.
        // Seule exception : les réglages de sa propre agence.
        List<String> open = new ArrayList<>();
        Map<String, RequestMethod> routes = new TreeMap<>();
        mappings.getHandlerMethods()
                .forEach(
                        (info, method) -> {
                            for (String path : info.getPatternValues()) {
                                if (!path.startsWith("/api/v1/admin/")
                                        || path.startsWith("/api/v1/admin/organization/settings")) {
                                    continue;
                                }
                                var verbs = info.getMethodsCondition().getMethods();
                                for (RequestMethod verb :
                                        verbs.isEmpty() ? Set.of(RequestMethod.GET) : verbs) {
                                    routes.put(verb + " " + path, verb);
                                }
                            }
                        });
        assertThat(routes).isNotEmpty();
        for (Map.Entry<String, RequestMethod> route : routes.entrySet()) {
            String pattern = route.getKey().substring(route.getKey().indexOf(' ') + 1);
            String path = VAR.matcher(pattern).replaceAll(ORG_A);
            int status =
                    mockMvc.perform(
                                    request(HttpMethod.valueOf(route.getValue().name()), path)
                                            .header("X-Org-Id", ORG_B)
                                            .with(asUser(ORG_B, "iso-admin", "ADMIN"))
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content("{}"))
                            .andReturn()
                            .getResponse()
                            .getStatus();
            // 403 attendu ; un 400 (identifiant ou corps illisible, refusé avant l'action) ne
            // donne rien non plus. Un 2xx serait une ouverture, un 500 une erreur à corriger.
            if (status != 403 && status != 400) {
                open.add(route.getKey() + " → " + status);
            }
        }
        settle();
        assertThat(open)
                .as("administration de la plateforme ouverte à un admin d'agence")
                .isEmpty();
    }

    /**
     * Routes communes à tous : le compte connecté, et le ping de santé public ({@code
     * SecurityConfig} le laisse ouvert, il ne renvoie que « UP » et l'heure).
     */
    private static final Set<String> OWNER_ALLOWED =
            Set.of(
                    "/api/v1/me",
                    "/api/v1/notifications/unread-count",
                    "/api/v1/observability/health");
}
