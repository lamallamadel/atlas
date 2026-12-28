package com.example.backend.agenda;

import static java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entity.Dossier;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.utils.OpenSlot;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Qui voit, qui modifie, quand : les règles d'agenda décidées le 2026-12-28. */
@BackendE2ETest
class AgendaBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-AGENDA";
    private static final LocalDateTime DAY = OpenSlot.in(3, 10);

    /** Membre de l'agence et son rôle. */
    private record Who(String id, String role) {}

    private static final Who AMINE = new Who("ag-amine", "AGENT");
    private static final Who SALMA = new Who("ag-salma", "AGENT");
    private static final Who NADIA = new Who("ag-nadia", "MANAGER");
    private static final Who OMAR = new Who("ag-omar", "MANAGER");
    private static final Who CHEF = new Who("ag-chef", "ADMIN");
    private static final Who COMPTA = new Who("ag-compta", "ACCOUNTANT");

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private AgencyStates states;
    @Autowired private EntityManager em;
    @MockitoSpyBean private TeamDirectoryService team;

    @BeforeEach
    void members() {
        List<TeamMemberResponse> all = new ArrayList<>();
        for (Who w : List.of(AMINE, SALMA, NADIA, OMAR, CHEF, COMPTA)) {
            all.add(new TeamMemberResponse(w.id(), "Nom " + w.id(), null, w.role(), true));
        }
        doReturn(new TeamDirectoryService.Team(all, true)).when(team).team(anyString(), anyBoolean());
    }

    private Dossier dossier(String client, String agent) {
        Dossier d = data.dossierBuilder().withOrgId(ORG).withLeadName(client).persist();
        d.setAssignedTo(agent);
        fresh();
        return d;
    }

    private void fresh() {
        em.flush();
        em.clear();
    }

    private ResultActions call(Who who, MockHttpServletRequestBuilder r) throws Exception {
        ResultActions out =
                mockMvc.perform(
                        r.header(TENANT_HEADER, ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .with(asUser(ORG, who.id(), who.role())));
        fresh();
        return out;
    }

    private ResultActions plan(Who who, Dossier d, String member, LocalDateTime at)
            throws Exception {
        return plan(who, d, member, at, at.plusHours(1), null);
    }

    private ResultActions plan(
            Who who, Dossier d, String member, LocalDateTime at, LocalDateTime end, Boolean confirm)
            throws Exception {
        Map<String, Object> in = new HashMap<>();
        in.put("dossierId", d.getId());
        in.put("startTime", ISO_LOCAL_DATE_TIME.format(at));
        in.put("endTime", ISO_LOCAL_DATE_TIME.format(end));
        in.put("assignedTo", member);
        in.put("location", "12 rue secrète");
        in.put("notes", "Code porte 4711");
        in.put("confirmOutsideHours", confirm);
        return call(
                who, post("/api/v1/appointments").content(objectMapper.writeValueAsString(in)));
    }

    private long planned(Who who, Dossier d, String member, LocalDateTime at) throws Exception {
        String body =
                plan(who, d, member, at)
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readTree(body).path("id").asLong();
    }

    private ResultActions edit(Who who, long id, String json) throws Exception {
        return call(who, put("/api/v1/appointments/" + id).content(json));
    }

    private JsonNode agenda(Who who) throws Exception {
        String body =
                call(
                                who,
                                get("/api/v1/agenda")
                                        .param("from", DAY.withHour(0) + ":00")
                                        .param("to", DAY.withHour(0).plusDays(1) + ":00"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readTree(body);
    }

    private ResultActions block(Who who, String title, LocalDateTime from, LocalDateTime to)
            throws Exception {
        return call(who, post("/api/v1/agenda/blocks").content(blockJson(title, from, to)));
    }

    private void restrictToOwnDossiers(boolean on) throws Exception {
        call(
                        CHEF,
                        put("/api/v1/team/settings")
                                .content("{\"restrictAgentsToOwnDossiers\":" + on + "}"))
                .andExpect(status().isOk());
    }

    private static String blockJson(String title, LocalDateTime from, LocalDateTime to) {
        return "{\"title\":\"%s\",\"startTime\":\"%s:00\",\"endTime\":\"%s:00\"}"
                .formatted(title, from, to);
    }

    /** Une ligne « Occupé » : quatre champs, et rien d'autre à lire. */
    private static void onlyBusy(JsonNode line, String member) {
        assertThat(line.path("kind").asText()).isEqualTo("BUSY");
        assertThat(line.path("userId").asText()).isEqualTo(member);
        assertThat(line.fieldNames())
                .toIterable()
                .containsExactlyInAnyOrder("kind", "startTime", "endTime", "userId", "userName");
    }

    @Test
    void un_agent_voit_occupe_chez_les_autres() throws Exception {
        Dossier d = dossier("Client Caché", CHEF.id());
        planned(CHEF, d, CHEF.id(), DAY);

        JsonNode seen = agenda(AMINE);
        assertThat(seen).hasSize(1);
        onlyBusy(seen.get(0), CHEF.id());
        assertThat(seen.toString()).doesNotContain("Caché", "secrète", "4711");
        call(AMINE, get("/api/v1/appointments"))
                .andExpect(jsonPath("$.totalElements").value(0));

        // Le manager non plus, pour l'administrateur.
        onlyBusy(agenda(NADIA).get(0), CHEF.id());
        call(NADIA, get("/api/v1/appointments"))
                .andExpect(jsonPath("$.totalElements").value(0));

        JsonNode own = agenda(CHEF);
        assertThat(own.get(0).path("kind").asText()).isEqualTo("APPOINTMENT");
        assertThat(own.get(0).path("appointment").path("leadName").asText())
                .isEqualTo("Client Caché");
        assertThat(own.get(0).path("appointment").path("editable").asBoolean()).isTrue();
    }

    /** « Toute l'agence » des Relances suit la même règle que l'agenda. */
    @Test
    void les_relances_ne_montrent_pas_l_agenda_des_autres() throws Exception {
        planned(CHEF, dossier("Client Caché", CHEF.id()), CHEF.id(), DAY);
        planned(AMINE, dossier("Client à Moi", AMINE.id()), null, DAY.plusHours(2));

        String all =
                call(AMINE, get("/api/v1/buyer-inbox"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        String appointments =
                objectMapper.readTree(all).path("appointments").toString();
        assertThat(appointments).contains("Client à Moi").doesNotContain("Caché");
    }

    @Test
    void la_direction_voit_agents_et_managers() throws Exception {
        planned(AMINE, dossier("Client A", AMINE.id()), null, DAY);
        planned(OMAR, dossier("Client O", OMAR.id()), null, DAY.plusHours(2));

        for (Who w : List.of(NADIA, CHEF)) {
            assertThat(agenda(w).toString()).contains("Client A", "Client O");
        }
        String salma = agenda(SALMA).toString();
        assertThat(salma).doesNotContain("Client A", "Client O").contains("BUSY");
    }

    @Test
    void modifier_ou_annuler_seulement_chez_soi_ou_en_dessous() throws Exception {
        Dossier d = dossier("Client", AMINE.id());
        long amine = planned(AMINE, d, null, DAY);
        long chef = planned(CHEF, dossier("Autre", CHEF.id()), null, DAY.plusHours(2));

        for (String change :
                List.of(
                        "{\"notes\":\"x\"}",
                        "{\"status\":\"CANCELLED\"}",
                        "{\"assignedTo\":\"ag-salma\"}")) {
            edit(SALMA, amine, change)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.detail").value(containsString("AGENDA_NOT_YOURS")));
            edit(NADIA, chef, change).andExpect(status().isForbidden());
        }
        call(
                        SALMA,
                        put("/api/v1/appointments/" + amine + "/reminder-strategy")
                                .param("strategy", "MINIMAL"))
                .andExpect(status().is4xxClientError());

        // Sur la page du dossier, le collègue lit sans pouvoir modifier.
        call(SALMA, get("/api/v1/appointments").param("dossierId", "" + d.getId()))
                .andExpect(jsonPath("$.content[0].location").value("12 rue secrète"))
                .andExpect(jsonPath("$.content[0].editable").value(false));

        edit(AMINE, amine, "{\"notes\":\"à moi\"}").andExpect(status().isOk());
        edit(NADIA, amine, "{\"assignedTo\":\"ag-salma\"}").andExpect(status().isOk());
        edit(CHEF, amine, "{\"status\":\"CANCELLED\"}").andExpect(status().isOk());
        edit(CHEF, chef, "{\"notes\":\"ok\"}").andExpect(status().isOk());
    }

    @Test
    void planifier_pour_un_autre_est_reserve_a_la_direction() throws Exception {
        Dossier d = dossier("Client", AMINE.id());
        plan(AMINE, d, SALMA.id(), DAY).andExpect(status().isForbidden());
        plan(NADIA, d, CHEF.id(), DAY).andExpect(status().isForbidden());
        plan(CHEF, d, COMPTA.id(), DAY).andExpect(status().isBadRequest());
        plan(CHEF, d, "inconnu", DAY).andExpect(status().isBadRequest());

        plan(NADIA, d, SALMA.id(), DAY).andExpect(status().isCreated());
        // Sans membre choisi, il est à celui qui le crée.
        plan(AMINE, d, null, DAY.plusHours(2))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.assignedTo").value(AMINE.id()));
    }

    @Test
    void retirer_l_agent_ne_donne_pas_le_rendez_vous_a_un_collegue() throws Exception {
        LocalDateTime at = OpenSlot.in(5, 10);
        Dossier d = dossier("Client de Salma", SALMA.id());
        long id = planned(AMINE, d, null, at);
        edit(AMINE, id, "{\"assignedTo\": \"\"}").andExpect(status().isForbidden());
        planned(SALMA, dossier("Autre client", SALMA.id()), null, at);
        edit(NADIA, id, "{\"assignedTo\": \"\"}").andExpect(status().isConflict());
    }

    @Test
    void un_changement_de_quelques_secondes_ne_cree_pas_de_chevauchement() throws Exception {
        LocalDateTime half = OpenSlot.in(5, 10).plusMinutes(30);
        LocalDateTime odd = half.plusSeconds(30);
        plan(AMINE, dossier("Premier", AMINE.id()), null, half.minusMinutes(30), odd, null)
                .andExpect(status().isCreated());
        long id = planned(AMINE, dossier("Second", AMINE.id()), null, odd);
        String json = objectMapper.writeValueAsString(java.util.Map.of("startTime", half));
        edit(AMINE, id, json).andExpect(status().isOk());
        assertThat(em.find(com.example.backend.entity.AppointmentEntity.class, id).getStartTime())
                .isEqualTo(odd);
    }

    @Test
    void dates_et_horaires() throws Exception {
        Dossier d = dossier("Client", AMINE.id());
        LocalDateTime far = LocalDateTime.now().withHour(10).withMinute(0).withSecond(0).withNano(0);
        plan(CHEF, d, null, far.plusYears(2))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("AGENDA_TOO_FAR")));
        plan(CHEF, d, null, far.minusDays(1))
                .andExpect(jsonPath("$.detail").value(containsString("AGENDA_PAST")));
        plan(CHEF, d, null, DAY, DAY.plusHours(5), true)
                .andExpect(jsonPath("$.detail").value(containsString("AGENDA_TOO_LONG")));

        LocalDateTime sunday = OpenSlot.nextSunday();
        plan(AMINE, d, null, sunday, sunday.plusHours(1), true)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("AGENDA_OUTSIDE_HOURS")));
        plan(NADIA, d, null, sunday).andExpect(status().isConflict());
        plan(NADIA, d, null, sunday, sunday.plusHours(1), true).andExpect(status().isCreated());
    }

    @Test
    void deux_rendez_vous_a_la_meme_heure_refuses_pour_tous() throws Exception {
        Dossier d = dossier("Client", AMINE.id());
        long first = planned(AMINE, d, null, DAY);

        // Le même enregistré deux fois, puis le même agent avec un autre client.
        plan(AMINE, d, null, DAY)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("AGENDA_CONFLICT")));
        Dossier other = dossier("Autre", AMINE.id());
        plan(CHEF, other, AMINE.id(), DAY.plusMinutes(30), DAY.plusMinutes(90), true)
                .andExpect(status().isConflict());
        // Le même client avec un autre agent.
        plan(CHEF, d, SALMA.id(), DAY).andExpect(status().isConflict());

        // Bout à bout, ce n'est pas un conflit ; déplacer dessus, si.
        long next = planned(AMINE, other, null, DAY.plusHours(1));
        edit(AMINE, next, "{\"startTime\":\"" + DAY + ":00\"}").andExpect(status().isConflict());
        edit(AMINE, next, "{\"notes\":\"même heure\"}").andExpect(status().isOk());

        // Annulé, il libère l'heure ; il ne revient pas si elle est reprise.
        edit(AMINE, first, "{\"status\":\"CANCELLED\"}").andExpect(status().isOk());
        assertThat(planned(AMINE, d, null, DAY)).isPositive();
        edit(AMINE, first, "{\"status\":\"SCHEDULED\"}").andExpect(status().isConflict());
    }

    @Test
    void mes_dossiers_seulement_mais_le_creneau_reste_pris() throws Exception {
        Dossier hidden = dossier("Client de Salma", SALMA.id());
        planned(NADIA, hidden, AMINE.id(), DAY);
        restrictToOwnDossiers(true);
        try {
            assertThat(agenda(AMINE).toString())
                    .doesNotContain("Client de Salma")
                    .contains("BUSY");
            plan(AMINE, dossier("Le mien", AMINE.id()), null, DAY)
                    .andExpect(status().isConflict());
        } finally {
            // Le réglage est gardé en mémoire d'un test à l'autre.
            restrictToOwnDossiers(false);
        }
    }

    @Test
    void creneau_personnel_prive_meme_pour_l_administrateur() throws Exception {
        String body =
                block(AMINE, "Médecin", DAY.withHour(7), DAY.withHour(11))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = objectMapper.readTree(body).path("blockId").asLong();

        assertThat(agenda(AMINE).get(0).path("title").asText()).isEqualTo("Médecin");
        JsonNode chef = agenda(CHEF);
        onlyBusy(chef.get(0), AMINE.id());
        assertThat(chef.toString()).doesNotContain("decin");

        String moved = blockJson("Vu", DAY.withHour(8), DAY.withHour(12));
        for (Who w : List.of(CHEF, NADIA, SALMA)) {
            call(w, put("/api/v1/agenda/blocks/" + id).content(moved))
                    .andExpect(status().isNotFound());
            call(w, delete("/api/v1/agenda/blocks/" + id)).andExpect(status().isNotFound());
        }
        // Personne ne met de visite dessus, et il ne se pose pas sur une visite.
        Dossier d = dossier("Client", AMINE.id());
        plan(CHEF, d, AMINE.id(), DAY).andExpect(status().isConflict());
        planned(AMINE, d, null, DAY.withHour(15));
        block(AMINE, "Réunion", DAY.withHour(14), DAY.withHour(16)).andExpect(status().isConflict());
        block(AMINE, " ", DAY.withHour(17), DAY.withHour(18)).andExpect(status().isBadRequest());
        block(AMINE, "Congé", DAY.plusDays(1), DAY.plusDays(32)).andExpect(status().isBadRequest());

        call(AMINE, put("/api/v1/agenda/blocks/" + id).content(moved))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Vu"));
        call(AMINE, delete("/api/v1/agenda/blocks/" + id)).andExpect(status().isNoContent());
        assertThat(agenda(AMINE)).hasSize(1);
    }

    @Test
    void acces_refuse_hors_agence_et_en_lecture_seule() throws Exception {
        String json = blockJson("Réunion", DAY, DAY.plusHours(1));
        call(COMPTA, get("/api/v1/agenda").param("from", DAY + ":00").param("to", DAY + ":00"))
                .andExpect(status().isForbidden());
        call(COMPTA, post("/api/v1/agenda/blocks").content(json)).andExpect(status().isForbidden());
        call(
                        AMINE,
                        get("/api/v1/agenda")
                                .param("from", DAY + ":00")
                                .param("to", DAY.plusDays(63) + ":00"))
                .andExpect(status().isBadRequest());

        String body =
                block(AMINE, "Réunion", DAY, DAY.plusHours(1))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = objectMapper.readTree(body).path("blockId").asLong();
        mockMvc.perform(
                        delete("/api/v1/agenda/blocks/" + id)
                                .header(TENANT_HEADER, "ORG-AUTRE")
                                .with(asUser("ORG-AUTRE", AMINE.id(), "ADMIN")))
                .andExpect(status().isNotFound());

        states.readOnly(ORG);
        fresh();
        block(AMINE, "Réunion", DAY.plusHours(2), DAY.plusHours(3))
                .andExpect(status().isPaymentRequired());
    }
}
