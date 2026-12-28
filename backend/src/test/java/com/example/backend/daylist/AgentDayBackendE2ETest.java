package com.example.backend.daylist;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.utils.OpenSlot;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** La journée d'un agent : chercher, appeler, fixer la visite, conclure, et ce qui l'attend. */
@BackendE2ETest
class AgentDayBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-JOURNEE";
    private static final String B = "ORG-JOURNEE-B";

    @Autowired private jakarta.persistence.EntityManager em;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AnnonceRepository annonces;

    @Test
    void search_findsAClient_byPartialNameWithoutAccentAndByPhone_inHisAgencyOnly()
            throws Exception {
        long id = create("Zoé Bénjelloun", "0612 34-56 78");
        sync();
        for (String q : new String[] {"benjel", "ZOE", "0612345678", "+212612345678"}) {
            call(A, get("/api/v1/search").param("q", q))
                    .andExpect(status().isOk())
                    .andExpect(
                            jsonPath("$.results[?(@.type=='dossier')].id")
                                    .value(hasItem((int) id)));
            call(B, get("/api/v1/search").param("q", q))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.results.length()").value(0));
        }
    }

    @Test
    void duplicate_isFound_whateverTheSpelling() throws Exception {
        long id = create("Karim", "06 61 11 22 33");
        sync();
        for (String phone : new String[] {"0661112233", "+212661112233", "00212 661-112233"}) {
            call(A, get("/api/v1/dossiers/check-duplicates").param("leadPhone", phone))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].id").value(hasItem((int) id)));
        }
        call(A, get("/api/v1/dossiers/check-duplicates").param("leadPhone", "0661112234"))
                .andExpect(status().isNoContent());
    }

    @Test
    void answeredCallThenVisit_moveTheStatus() throws Exception {
        long id = create("Samira", "0633001001");
        callLog(id, "NO_ANSWER");
        expectStatus(id, "CRM_NEW");
        callLog(id, "ANSWERED");
        expectStatus(id, "CRM_QUALIFYING");
        visit(id, 3);
        expectStatus(id, "CRM_VISIT_PLANNED");
        // Un deuxième rendez-vous ne change plus rien.
        visit(id, 4);
        expectStatus(id, "CRM_VISIT_PLANNED");
    }

    @Test
    void visitOnAMandate_leavesItsStatus() throws Exception {
        long id = create("Propriétaire", "0633001002", "CRM_MANDATE_SALE");
        String before = json(call(A, get("/api/v1/dossiers/" + id)), "statusCode");
        visit(id, 2);
        expectStatus(id, before);
    }

    @Test
    void sale_keepsPropertyAndPrice_withdrawsTheListing_andCancelsVisits() throws Exception {
        long listing = listing(A);
        long id = create("Acheteuse", "0633001003");
        visit(id, 2);
        call(A, get("/api/v1/dossiers/" + id + "/sale"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rental").value(false))
                .andExpect(jsonPath("$.upcoming.length()").value(1));

        call(A, sale(id, listing, null, LocalDate.now())).andExpect(status().isBadRequest());
        call(A, sale(id, listing, 950_000, LocalDate.now().plusDays(1)))
                .andExpect(status().isBadRequest());
        call(A, sale(id, listing(B), 950_000, LocalDate.now())).andExpect(status().isNotFound());
        call(B, sale(id, null, 950_000, LocalDate.now())).andExpect(status().isNotFound());
        expectStatus(id, "CRM_VISIT_PLANNED");

        call(A, sale(id, listing, 950_000, LocalDate.now())).andExpect(status().isNoContent());
        expectStatus(id, "CRM_CLOSED_WON");
        call(A, get("/api/v1/dossiers/" + id + "/deal"))
                .andExpect(jsonPath("$.sale.annonceId").value((int) listing))
                .andExpect(jsonPath("$.sale.finalPrice").value(950_000))
                .andExpect(jsonPath("$.sale.closedOn").value(LocalDate.now().toString()));
        call(A, get("/api/v1/annonces/" + listing))
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
        call(A, get("/api/v1/appointments").param("dossierId", "" + id))
                .andExpect(jsonPath("$.content[*].status").value(contains("CANCELLED")));
    }

    @Test
    void won_withoutPriceAndDate_isRefused_byEveryStatusRoute() throws Exception {
        long id = create("Sans prix", "0633001013");
        visit(id, 2);
        String won = "{\"statusCode\":\"CRM_CLOSED_WON\"}";
        call(A, patch("/api/v1/dossiers/" + id + "/status").content(won))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("prix final")));
        call(A, patch("/api/v1/dossiers/" + id + "/status").content("{\"status\":\"WON\"}"))
                .andExpect(status().isBadRequest());
        call(A, patch("/api/v2/dossiers/" + id + "/status").content(won))
                .andExpect(status().isBadRequest());
        call(
                        A,
                        post("/api/v1/dossiers/bulk-assign")
                                .content("{\"ids\":[" + id + "],\"status\":\"WON\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").value(0))
                .andExpect(jsonPath("$.errors[0].message").value(containsString("prix final")));
        // Une autre agence n'apprend rien du dossier.
        call(B, patch("/api/v1/dossiers/" + id + "/status").content(won))
                .andExpect(status().isNotFound());
        expectStatus(id, "CRM_VISIT_PLANNED");
    }

    @Test
    void wrongMethodOrFormat_isNotAServerError() throws Exception {
        call(A, put("/api/v1/dossiers/1/sale").content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", containsString("POST")))
                .andExpect(jsonPath("$.status").value(405));
        mockMvc.perform(
                        post("/api/v1/dossiers")
                                .contentType(MediaType.TEXT_PLAIN)
                                .content("x")
                                .header("X-Org-Id", A)
                                .with(asUser(A, "admin-" + A, "ADMIN")))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void sale_isRefused_beforeAVisit_andBeforeTheCompromise() throws Exception {
        long lead = create("Trop tôt", "0633001004");
        call(A, sale(lead, null, 100, LocalDate.now())).andExpect(status().isConflict());
        long mandate = create("Mandat", "0633001005", "CRM_MANDATE_SALE");
        call(A, get("/api/v1/dossiers/" + mandate + "/sale")).andExpect(status().isOk());
        call(A, sale(mandate, null, 100, LocalDate.now())).andExpect(status().isConflict());
    }

    @Test
    void dayList_showsWhatWaits() throws Exception {
        long fresh = create("Sans réponse", "0633001006");
        long called = create("Rappelé", "0633001007");
        call(
                        A,
                        post("/api/v1/dossiers/" + called + "/calls")
                                .content(
                                        body(
                                                Map.of(
                                                        "outcome",
                                                        "NO_ANSWER",
                                                        "callbackAt",
                                                        at(LocalDateTime.now().plusMinutes(2))))))
                .andExpect(status().is2xxSuccessful());
        long planned = create("Visite prévue", "0633001008");
        visit(planned, 2);
        long silent = create("Silencieuse", "0633001009");
        callLog(silent, "ANSWERED");
        sync();
        jdbc.update("UPDATE activity SET created_at = ? WHERE dossier_id = ?", old(), silent);
        jdbc.update("UPDATE dossier SET created_at = ? WHERE id = ?", old(), silent);
        jdbc.update("UPDATE task SET due_date = ? WHERE dossier_id = ?", old(), called);

        call(A, get("/api/v1/buyer-inbox"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unanswered[*].dossierId").value(contains((int) fresh)))
                .andExpect(jsonPath("$.tasks[*].dossierId").value(contains((int) called)))
                .andExpect(jsonPath("$.tasks[0].late").value(true))
                .andExpect(jsonPath("$.silent[*].dossierId").value(contains((int) silent)))
                .andExpect(jsonPath("$.appointments[*].dossierId").value(contains((int) planned)))
                .andExpect(jsonPath("$.counts.UNANSWERED").value(1));
        call(B, get("/api/v1/buyer-inbox"))
                .andExpect(jsonPath("$.unanswered.length()").value(0))
                .andExpect(jsonPath("$.appointments.length()").value(0));

        // Une visite confirmée ou reportée reste à venir, comme sur la page de l'annonce.
        for (String status : new String[] {"CONFIRMED", "RESCHEDULED"}) {
            jdbc.update("UPDATE appointment SET status = ? WHERE dossier_id = ?", status, planned);
            call(A, get("/api/v1/buyer-inbox"))
                    .andExpect(
                            jsonPath("$.appointments[*].dossierId")
                                    .value(contains((int) planned)));
        }

        // Pris par un collègue : il quitte ma liste, pas celle de l'agence.
        jdbc.update("UPDATE dossier SET assigned_to = 'collegue' WHERE id = ?", fresh);
        call(A, get("/api/v1/buyer-inbox").param("mine", "true"))
                .andExpect(jsonPath("$.unanswered[*].dossierId").value(not(hasItem((int) fresh))));
    }

    private static LocalDateTime old() {
        return LocalDateTime.now().minusDays(5);
    }

    private long listing(String org) {
        Annonce a = new Annonce();
        a.setOrgId(org);
        a.setTitle("Appartement");
        a.setCity("Tanger");
        a.setType(AnnonceType.SALE);
        a.setStatus(AnnonceStatus.PUBLISHED);
        a.setPrice(new BigDecimal("1000000"));
        return annonces.saveAndFlush(a).getId();
    }

    private MockHttpServletRequestBuilder sale(
            long dossier, Long listing, Integer price, LocalDate on) throws Exception {
        Map<String, Object> in = new HashMap<>();
        in.put("annonceId", listing);
        in.put("finalPrice", price);
        in.put("closedOn", on.toString());
        in.put("withdrawListing", true);
        in.put("cancelAppointments", true);
        return post("/api/v1/dossiers/" + dossier + "/sale").content(body(in));
    }

    private void visit(long dossier, int days) throws Exception {
        LocalDateTime start = OpenSlot.in(days, 10);
        call(
                        A,
                        post("/api/v1/appointments")
                                .content(
                                        body(
                                                Map.of(
                                                        "dossierId",
                                                        dossier,
                                                        "startTime",
                                                        at(start),
                                                        "endTime",
                                                        at(start.plusHours(1)),
                                                        "status",
                                                        "SCHEDULED"))))
                .andExpect(status().isCreated());
        sync();
    }

    private void callLog(long dossier, String outcome) throws Exception {
        call(
                        A,
                        post("/api/v1/dossiers/" + dossier + "/calls")
                                .content(body(Map.of("outcome", outcome))))
                .andExpect(status().is2xxSuccessful());
        sync();
    }

    private void expectStatus(long id, String code) throws Exception {
        sync();
        call(A, get("/api/v1/dossiers/" + id)).andExpect(jsonPath("$.statusCode").value(code));
    }

    private long create(String name, String phone) throws Exception {
        return create(name, phone, "CRM_LEAD_BUY");
    }

    private long create(String name, String phone, String type) throws Exception {
        return Long.parseLong(
                json(
                        call(
                                        A,
                                        post("/api/v1/dossiers")
                                                .content(
                                                        body(
                                                                Map.of(
                                                                        "leadName",
                                                                        name,
                                                                        "leadPhone",
                                                                        phone,
                                                                        "caseType",
                                                                        type))))
                                .andExpect(status().isCreated()),
                        "id"));
    }

    private String json(ResultActions r, String field) throws Exception {
        return objectMapper
                .readTree(r.andReturn().getResponse().getContentAsString())
                .get(field)
                .asText();
    }

    private String body(Object o) throws Exception {
        return objectMapper.writeValueAsString(o);
    }

    private static String at(LocalDateTime t) {
        return t.truncatedTo(ChronoUnit.SECONDS).toString();
    }

    private void sync() {
        em.flush();
        em.clear();
    }

    private ResultActions call(String org, MockHttpServletRequestBuilder r) throws Exception {
        return mockMvc.perform(
                r.contentType(MediaType.APPLICATION_JSON)
                        .header("X-Org-Id", org)
                        .with(asUser(org, "admin-" + org, "ADMIN")));
    }
}
