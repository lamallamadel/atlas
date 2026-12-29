package com.example.backend.meetings;

import static java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Une agence de six membres, pour les tests d'Atlas Meeting. */
@BackendE2ETest
abstract class MeetingTestBase extends BaseBackendE2ETest {

    static final String ORG = "ORG-MEETING";
    static final String OTHER_ORG = "ORG-MEETING-B";

    record Who(String org, String id, String role) {
        Who(String id, String role) {
            this(ORG, id, role);
        }
    }

    static final Who OMAR = new Who("mt-omar", "AGENT");
    static final Who SALMA = new Who("mt-salma", "AGENT");
    static final Who NADIA = new Who("mt-nadia", "MANAGER");
    static final Who CHEF = new Who("mt-chef", "ADMIN");
    static final Who COMPTA = new Who("mt-compta", "ACCOUNTANT");
    static final Who PARTI = new Who("mt-parti", "AGENT");
    static final Who AILLEURS = new Who(OTHER_ORG, "mt-ailleurs", "ADMIN");

    @Autowired BackendE2ETestDataBuilder data;
    @Autowired AgencyStates states;
    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean TeamDirectoryService team;

    /**
     * Le réglage « mes dossiers » reste quelques secondes en mémoire, même quand le test qui l'a
     * allumé est annulé : chaque test repart de « tout visible ».
     */
    @BeforeEach
    void members() throws Exception {
        states.agency(ORG);
        states.agency(OTHER_ORG);
        directory(ORG, OMAR, SALMA, NADIA, CHEF, COMPTA, PARTI);
        directory(OTHER_ORG, AILLEURS);
        call(CHEF, put("/api/v1/team/settings").content("{\"restrictAgentsToOwnDossiers\":false}"))
                .andExpect(status().isOk());
        fresh();
    }

    /** PARTI est le seul compte désactivé. */
    void directory(String org, Who... who) {
        List<TeamMemberResponse> all =
                Stream.of(who)
                        .map(
                                w ->
                                        new TeamMemberResponse(
                                                w.id(),
                                                "Nom " + w.id(),
                                                null,
                                                w.role(),
                                                w != PARTI))
                        .toList();
        doReturn(new TeamDirectoryService.Team(all, true)).when(team).team(eq(org), anyBoolean());
    }

    void fresh() {
        em.flush();
        em.clear();
    }

    ResultActions call(Who who, MockHttpServletRequestBuilder r) throws Exception {
        ResultActions out =
                mockMvc.perform(
                        r.header(TENANT_HEADER, who.org())
                                .contentType(MediaType.APPLICATION_JSON)
                                .with(asUser(who.org(), who.id(), who.role())));
        fresh();
        return out;
    }

    JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    static String iso(LocalDateTime at) {
        return ISO_LOCAL_DATE_TIME.format(at);
    }

    long notifications(Who who) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE org_id = ? AND recipient = ?",
                Long.class,
                who.org(),
                who.id());
    }
}
