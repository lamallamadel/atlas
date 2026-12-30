package com.example.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.DossierStatusHistoryRepository;
import com.example.backend.service.DossierStatusCodeValidationService;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Matrice des changements de statut (lot T1 de la stratégie de tests) : pour chaque type de dossier
 * du catalogue système, chaque paire (statut de départ, statut d'arrivée) passe par l'API {@code
 * PATCH /api/v1/dossiers/{id}/status}, et {@code GET /transitions} est comparé au catalogue pour
 * chaque rôle. Les cas sont générés depuis {@link DossierWorkflowCatalog} : un nouvel état ou une
 * nouvelle transition est testé sans écrire de test.
 *
 * <p>Règle de choix du rôle : une transition permise est jouée par le rôle le moins privilégié qui
 * y a droit ; une transition interdite, par l'administrateur (si lui est refusé, tout le monde
 * l'est).
 */
@BackendE2ETest
class TransitionMatrixBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-001";
    private static final List<String> ROLES = List.of("AGENT", "MANAGER", "ADMIN");
    private static final AtomicInteger PHONES = new AtomicInteger();

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private DossierRepository dossierRepository;
    @Autowired private DossierStatusHistoryRepository historyRepository;
    @Autowired private DossierStatusCodeValidationService referential;
    @PersistenceContext private EntityManager entityManager;

    enum Kind {
        /** Transition du catalogue, rôle autorisé, exigences remplies : acceptée. */
        ALLOWED,
        /** Transition du catalogue réservée à d'autres rôles : refusée. */
        ROLE_DENIED,
        /** Transition du catalogue, une exigence de l'état d'arrivée manque : refusée. */
        MISSING_REQUIREMENT,
        /** Raison de perte hors du référentiel du type de dossier : refusée. */
        UNKNOWN_LOSS_REASON,
        /**
         * Pas de transition dans le catalogue (y compris vers le même état ou un état clos) :
         * refusée.
         */
        NOT_IN_WORKFLOW
    }

    record Case(String caseType, String from, String to, Kind kind, String role, String missing) {
        @Override
        public String toString() {
            String detail = missing == null ? "" : " sans " + missing;
            return caseType + " " + from + " → " + to + " · " + role + " · " + kind + detail;
        }
    }

    // ----------------------------------------------------------------------------------------
    // Génération des cas depuis le catalogue
    // ----------------------------------------------------------------------------------------

    static Stream<Arguments> transitions() {
        List<Case> cases = new ArrayList<>();
        for (String caseType : new TreeSet<>(DossierWorkflowCatalog.SYSTEM_CASE_TYPES)) {
            DossierWorkflow w = DossierWorkflowCatalog.systemWorkflow(caseType).orElseThrow();
            for (String from : w.stateCodes()) {
                for (String to : w.stateCodes()) {
                    var rule = w.transition(from, to);
                    if (rule.isEmpty()) {
                        cases.add(
                                new Case(caseType, from, to, Kind.NOT_IN_WORKFLOW, "ADMIN", null));
                        continue;
                    }
                    List<String> allowed = rule.get().allowedRoles();
                    String weakest =
                            allowed.isEmpty()
                                    ? "AGENT"
                                    : ROLES.stream()
                                            .filter(allowed::contains)
                                            .findFirst()
                                            .orElseThrow();
                    cases.add(new Case(caseType, from, to, Kind.ALLOWED, weakest, null));
                    for (String role : ROLES) {
                        if (!allowed.isEmpty() && !allowed.contains(role)) {
                            cases.add(new Case(caseType, from, to, Kind.ROLE_DENIED, role, null));
                        }
                    }
                    for (String req : requirements(w, rule.get(), to)) {
                        cases.add(
                                new Case(
                                        caseType,
                                        from,
                                        to,
                                        Kind.MISSING_REQUIREMENT,
                                        weakest,
                                        req));
                        if ("lossReason".equals(req)) {
                            cases.add(
                                    new Case(
                                            caseType,
                                            from,
                                            to,
                                            Kind.UNKNOWN_LOSS_REASON,
                                            weakest,
                                            null));
                        }
                    }
                }
            }
            // Un code d'un autre workflow n'est jamais accepté.
            Set<String> foreign = new TreeSet<>();
            for (String other : DossierWorkflowCatalog.SYSTEM_CASE_TYPES) {
                foreign.addAll(
                        DossierWorkflowCatalog.systemWorkflow(other).orElseThrow().stateCodes());
            }
            foreign.removeAll(w.stateCodes());
            for (String code : foreign) {
                cases.add(
                        new Case(
                                caseType,
                                w.initialState(),
                                code,
                                Kind.NOT_IN_WORKFLOW,
                                "ADMIN",
                                null));
            }
        }
        return cases.stream().map(Arguments::of);
    }

    static Stream<Arguments> offers() {
        List<Arguments> out = new ArrayList<>();
        for (String caseType : new TreeSet<>(DossierWorkflowCatalog.SYSTEM_CASE_TYPES)) {
            DossierWorkflow w = DossierWorkflowCatalog.systemWorkflow(caseType).orElseThrow();
            for (String state : w.stateCodes()) {
                for (String role : ROLES) {
                    out.add(Arguments.of(caseType, state, role));
                }
            }
        }
        return out.stream();
    }

    private static Set<String> requirements(
            DossierWorkflow w, DossierWorkflow.Transition rule, String to) {
        Set<String> req = new LinkedHashSet<>(rule.requiredFields());
        w.state(to).ifPresent(s -> req.addAll(s.requires()));
        return req;
    }

    // ----------------------------------------------------------------------------------------
    // Tests
    // ----------------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("transitions")
    void statusChange(Case c) throws Exception {
        DossierWorkflow w = DossierWorkflowCatalog.systemWorkflow(c.caseType()).orElseThrow();
        Dossier dossier = dossierAt(c.caseType(), c.from());
        Set<String> requires =
                w.transition(c.from(), c.to())
                        .map(rule -> requirements(w, rule, c.to()))
                        .orElse(Set.of());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("statusCode", c.to());
        for (String req : requires) {
            if (req.equals(c.missing())) {
                continue;
            }
            switch (req) {
                case "lossReason" ->
                        body.put(
                                "lossReason",
                                c.kind() == Kind.UNKNOWN_LOSS_REASON
                                        ? "RAISON_INCONNUE"
                                        : lossReason(c.caseType()));
                case "appointment" -> appointmentFor(dossier, AppointmentStatus.SCHEDULED);
                case "startedAppointment", "completedAppointment" -> appointmentFor(dossier, AppointmentStatus.COMPLETED);
                default ->
                        throw new AssertionError(
                                "Exigence non gérée par la matrice : "
                                        + req
                                        + " — ajoutez comment la satisfaire.");
            }
        }

        // « Perdu » choisi par un membre demande sa raison dans tous les types de dossier.
        if (c.kind() == Kind.ALLOWED
                && w.state(c.to()).map(s -> s.stage() == DossierWorkflow.Stage.LOST).orElse(false)) {
            body.putIfAbsent("lossReason", lossReason(c.caseType()));
        }

        long historyBefore = historyCount(dossier.getId());
        if (c.kind() == Kind.ALLOWED && isSale(c, w)) {
            concludeSale(c, dossier, body, historyBefore);
            return;
        }
        MvcResult result =
                mockMvc.perform(
                                patch("/api/v1/dossiers/" + dossier.getId() + "/status")
                                        .header("X-Org-Id", ORG)
                                        .with(as(c.role()))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(body)))
                        .andReturn();
        int http = result.getResponse().getStatus();
        String response = result.getResponse().getContentAsString();
        entityManager.flush();
        entityManager.clear();
        Dossier after = dossierRepository.findById(dossier.getId()).orElseThrow();

        if (c.kind() == Kind.ALLOWED) {
            assertThat(http).as("%s → réponse %s", c, response).isEqualTo(200);
            JsonNode json = objectMapper.readTree(response);
            DossierStatus projected =
                    DossierStatusCodes.project(c.to(), w.state(c.to()).orElseThrow());
            assertThat(json.get("statusCode").asText()).isEqualTo(c.to());
            assertThat(json.get("status").asText()).isEqualTo(projected.name());
            assertThat(after.getStatusCode()).isEqualTo(c.to());
            assertThat(after.getStatus()).isEqualTo(projected);
            assertThat(historyCount(dossier.getId()))
                    .as("une ligne d'historique pour %s", c)
                    .isEqualTo(historyBefore + 1);
            return;
        }

        assertThat(http).as("%s doit être refusé ; réponse %s", c, response).isEqualTo(400);
        assertThat(after.getStatusCode()).as("statut inchangé après %s", c).isEqualTo(c.from());
        assertThat(historyCount(dossier.getId()))
                .as("pas d'historique après %s", c)
                .isEqualTo(historyBefore);
        switch (c.kind()) {
            case ROLE_DENIED ->
                    assertThat(response)
                            .contains("roleAuthorizationError", "Votre rôle ne permet pas");
            case MISSING_REQUIREMENT ->
                    assertThat(response)
                            .contains(c.missing())
                            .doesNotContain("Workflow validation failed");
            case UNKNOWN_LOSS_REASON -> assertThat(response).contains("INVALID_LOSS_REASON");
            default -> {}
        }
    }

    @ParameterizedTest(name = "{0} {1} · {2} : actions proposées")
    @MethodSource("offers")
    void offeredTransitionsMatchTheCatalog(String caseType, String state, String role)
            throws Exception {
        DossierWorkflow w = DossierWorkflowCatalog.systemWorkflow(caseType).orElseThrow();
        Dossier dossier = dossierAt(caseType, state);

        Set<String> expected = new TreeSet<>();
        for (String target : w.targetsFrom(state)) {
            List<String> allowed = w.transition(state, target).orElseThrow().allowedRoles();
            if (allowed.isEmpty() || allowed.contains(role)) {
                expected.add(target);
            }
        }

        String body =
                mockMvc.perform(
                                get("/api/v1/dossiers/" + dossier.getId() + "/transitions")
                                        .header("X-Org-Id", ORG)
                                        .with(as(role)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode json = objectMapper.readTree(body);
        Set<String> offered = new TreeSet<>();
        for (JsonNode t : json.get("transitions")) {
            offered.add(t.get("statusCode").asText());
            Set<String> requires = new TreeSet<>();
            t.get("requires").forEach(r -> requires.add(r.asText()));
            assertThat(requires)
                    .as("exigences annoncées pour %s → %s", state, t.get("statusCode").asText())
                    .isEqualTo(
                            new TreeSet<>(
                                    requirements(
                                            w,
                                            w.transition(state, t.get("statusCode").asText())
                                                    .orElseThrow(),
                                            t.get("statusCode").asText())));
        }
        assertThat(json.get("statusCode").asText()).isEqualTo(state);
        assertThat(offered)
                .as("actions proposées à %s depuis %s (%s)", role, state, caseType)
                .isEqualTo(expected);
    }

    // ----------------------------------------------------------------------------------------
    // Préparation
    // ----------------------------------------------------------------------------------------

    private RequestPostProcessor as(String role) {
        return asUser(ORG, "matrice-" + role.toLowerCase(), role);
    }

    private static boolean isSale(Case c, DossierWorkflow w) {
        return DossierWorkflowCatalog.concludesWithPrice(c.caseType())
                && w.state(c.to()).orElseThrow().stage() == DossierWorkflow.Stage.WON;
    }

    /** Acheteur, locataire ou mandat : le statut seul est refusé, prix et date le gagnent. */
    private void concludeSale(Case c, Dossier dossier, Map<String, Object> body, long historyBefore)
            throws Exception {
        String path = "/api/v1/dossiers/" + dossier.getId();
        mockMvc.perform(
                        patch(path + "/status")
                                .header("X-Org-Id", ORG)
                                .with(as(c.role()))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest());
        entityManager.flush();
        entityManager.clear();
        assertThat(dossierRepository.findById(dossier.getId()).orElseThrow().getStatusCode())
                .isEqualTo(c.from());
        assertThat(historyCount(dossier.getId())).isEqualTo(historyBefore);

        mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                        path + "/sale")
                                .header("X-Org-Id", ORG)
                                .with(as(c.role()))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"finalPrice\":900000,\"closedOn\":\""
                                                + java.time.LocalDate.now()
                                                + "\"}"))
                .andExpect(status().isNoContent());
        entityManager.flush();
        entityManager.clear();
        Dossier after = dossierRepository.findById(dossier.getId()).orElseThrow();
        assertThat(after.getStatusCode()).isEqualTo(c.to());
        assertThat(after.getStatus()).isEqualTo(DossierStatus.WON);
        assertThat(historyCount(dossier.getId())).isEqualTo(historyBefore + 1);
    }

    /** Un dossier placé directement dans l'état de départ (préparation, pas l'action testée). */
    private Dossier dossierAt(String caseType, String code) {
        DossierWorkflow w = DossierWorkflowCatalog.systemWorkflow(caseType).orElseThrow();
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withCaseType(caseType)
                        .withLeadName("Matrice " + code)
                        .withLeadPhone(String.format("+2126%08d", PHONES.incrementAndGet()))
                        .persist();
        // setStatus réécrit le code depuis l'enum : le code explicite vient après.
        d.setStatus(DossierStatusCodes.project(code, w.state(code).orElseThrow()));
        d.setStatusCode(code);
        Dossier saved = dossierRepository.saveAndFlush(d);
        entityManager.clear();
        return saved;
    }

    private void appointmentFor(Dossier dossier, AppointmentStatus status) {
        testDataBuilder
                .appointmentBuilder()
                .withOrgId(ORG)
                .withDossier(dossierRepository.findById(dossier.getId()).orElseThrow())
                .withStatus(status)
                .withTimeRange(
                        LocalDateTime.now().plusDays(2),
                        LocalDateTime.now().plusDays(2).plusHours(1))
                .persist();
        entityManager.flush();
        entityManager.clear();
    }

    private String lossReason(String caseType) {
        String previous = TenantContext.getOrgId();
        TenantContext.setOrgId(ORG);
        try {
            var options = referential.options(DossierWorkflowCatalog.lossReasonCategory(caseType));
            assertThat(options).as("raisons de perte pour %s", caseType).isNotEmpty();
            return options.get(0).code();
        } finally {
            TenantContext.setOrgId(previous);
        }
    }

    private long historyCount(Long dossierId) {
        entityManager.flush();
        return historyRepository.findAll().stream()
                .filter(h -> dossierId.equals(h.getDossierId()))
                .count();
    }
}
