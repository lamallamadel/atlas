package com.example.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.DossierStatusHistory;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.DossierStatusHistoryRepository;
import com.example.backend.service.RetiredStatusRepriseService;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Parcours du mandat de location après le lancement (SF-03, décision D17, EX-CRM-076 à 080) :
 * candidature reçue, dossier complet, accord du bailleur, bail signé. Le mandat de vente garde
 * offre, négociation et compromis. L'agence qui a publié son workflow avec les anciennes étapes le
 * garde ; si elle revient au parcours standard, ses dossiers sont repris.
 *
 * <p>Les passages permis, un à un et par rôle, sont joués par {@link
 * TransitionMatrixBackendE2ETest}, généré depuis le catalogue. Ce lot n'ajoute aucune route : les
 * cas de rôle, d'autre agence, d'agent restreint, de lecture seule et de module coupé de {@code
 * PATCH /dossiers/{id}/status} et des routes du workflow sont déjà couverts par leurs tests
 * (DossierStatusBackendE2ETest, AgencyWorkflowEditorBackendE2ETest).
 */
@BackendE2ETest
class RentMandateJourneyBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-RENT-JOURNEY-A";
    private static final String B = "ORG-RENT-JOURNEY-B";
    private static final String RENT = DossierWorkflowCatalog.RENT_MANDATE;
    private static final String SALE = "CRM_MANDATE_SALE";
    private static final String WORKFLOWS = "/api/v1/workflow/definitions";

    @Autowired private DossierRepository dossiers;
    @Autowired private DossierStatusHistoryRepository history;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, role.toLowerCase() + "-" + org, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private long mandate(String org, String caseType) throws Exception {
        return json(send(
                                as(post("/api/v1/dossiers"), org, "ADMIN"),
                                Map.of("leadName", "Bailleur parcours", "caseType", caseType))
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private JsonNode view(String org, long dossier) throws Exception {
        return json(
                mockMvc.perform(
                                as(
                                        get("/api/v1/dossiers/" + dossier + "/transitions"),
                                        org,
                                        "AGENT"))
                        .andExpect(status().isOk()));
    }

    private List<String> codes(JsonNode list) {
        List<String> out = new ArrayList<>();
        list.forEach(o -> out.add(o.get("statusCode").asText()));
        return out;
    }

    private ResultActions move(String org, long dossier, String code) throws Exception {
        return send(
                as(patch("/api/v1/dossiers/" + dossier + "/status"), org, "AGENT"),
                Map.of("statusCode", code));
    }

    private String code(long dossier) {
        return dossiers.findById(dossier).orElseThrow().getStatusCode();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(JsonNode node) {
        return objectMapper.convertValue(node, Map.class);
    }

    @Test
    void rentMandate_goesFromApplicationToLease_stepByStep() throws Exception {
        long d = mandate(A, RENT);
        DossierWorkflow rent = DossierWorkflowCatalog.systemWorkflow(RENT).orElseThrow();

        // La fiche montre les étapes du catalogue, dans l'ordre, sans « Perdu ».
        JsonNode start = view(A, d);
        assertThat(codes(start.get("steps")))
                .containsExactlyElementsOf(
                        rent.states().stream()
                                .filter(s -> s.stage() != DossierWorkflow.Stage.LOST)
                                .map(DossierWorkflow.State::code)
                                .toList());
        Map<String, String> labels = new java.util.LinkedHashMap<>();
        start.get("steps")
                .forEach(s -> labels.put(s.get("statusCode").asText(), s.get("label").asText()));
        assertThat(labels)
                .containsEntry("CRM_APPLICATION_RECEIVED", "Candidature reçue")
                .containsEntry("CRM_APPLICATION_COMPLETE", "Dossier complet")
                .containsEntry("CRM_LANDLORD_APPROVED", "Accord du bailleur")
                .containsEntry("CRM_LEASE_SIGNED", "Bail signé")
                .doesNotContainKeys(
                        "CRM_OFFER_RECEIVED", "CRM_NEGOTIATION", "CRM_COMPROMISE_SIGNED");

        // Chaque étape ne propose que les passages du catalogue, puis le dossier avance.
        for (String next :
                List.of(
                        "CRM_MANDATE_SIGNED",
                        "CRM_LISTED",
                        "CRM_APPLICATION_RECEIVED",
                        "CRM_APPLICATION_COMPLETE",
                        "CRM_LANDLORD_APPROVED",
                        "CRM_LEASE_SIGNED")) {
            assertThat(codes(view(A, d).get("transitions")))
                    .as("depuis " + code(d))
                    .containsExactlyInAnyOrderElementsOf(rent.targetsFrom(code(d)))
                    .contains(next);
            move(A, d, next)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.statusCode").value(next));
        }

        // Relu : l'étape exacte, et le statut général que lisent les anciens rapports.
        mockMvc.perform(as(get("/api/v1/dossiers/" + d), A, "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value("CRM_LEASE_SIGNED"))
                .andExpect(jsonPath("$.status").value("APPOINTMENT"))
                .andExpect(jsonPath("$.caseType").value(RENT));
        JsonNode end = view(A, d);
        assertThat(end.get("statusLabel").asText()).isEqualTo("Bail signé");
        assertThat(codes(end.get("transitions")))
                .containsExactlyInAnyOrder("CRM_CLOSED_WON", "CRM_CLOSED_LOST");
    }

    @Test
    void stepsOfTheSaleMandate_areRefusedOnARentMandate_andNothingIsWritten() throws Exception {
        long d = mandate(A, RENT);
        move(A, d, "CRM_MANDATE_SIGNED").andExpect(status().isOk());
        move(A, d, "CRM_LISTED").andExpect(status().isOk());
        long lines = history.count();

        for (String retired :
                List.of("CRM_OFFER_RECEIVED", "CRM_NEGOTIATION", "CRM_COMPROMISE_SIGNED")) {
            move(A, d, retired).andExpect(status().isBadRequest());
        }
        // L'accord du bailleur ne se donne pas sans dossier complet.
        move(A, d, "CRM_APPLICATION_RECEIVED").andExpect(status().isOk());
        move(A, d, "CRM_LANDLORD_APPROVED").andExpect(status().isBadRequest());
        move(A, d, "CRM_LEASE_SIGNED").andExpect(status().isBadRequest());

        assertThat(code(d)).isEqualTo("CRM_APPLICATION_RECEIVED");
        assertThat(history.count()).isEqualTo(lines + 1);
        // Une candidature écartée : le bien revient en commercialisation.
        move(A, d, "CRM_LISTED").andExpect(status().isOk());
        assertThat(code(d)).isEqualTo("CRM_LISTED");
    }

    @Test
    void saleMandate_keepsOfferNegotiationAndCompromise() throws Exception {
        long d = mandate(A, SALE);
        assertThat(codes(view(A, d).get("steps")))
                .contains("CRM_OFFER_RECEIVED", "CRM_NEGOTIATION", "CRM_COMPROMISE_SIGNED")
                .doesNotContain(
                        "CRM_APPLICATION_RECEIVED",
                        "CRM_APPLICATION_COMPLETE",
                        "CRM_LANDLORD_APPROVED",
                        "CRM_LEASE_SIGNED");
        for (String next :
                List.of(
                        "CRM_MANDATE_SIGNED",
                        "CRM_LISTED",
                        "CRM_OFFER_RECEIVED",
                        "CRM_NEGOTIATION",
                        "CRM_COMPROMISE_SIGNED")) {
            move(A, d, next).andExpect(status().isOk());
        }
        move(A, d, "CRM_LEASE_SIGNED").andExpect(status().isBadRequest());
        assertThat(code(d)).isEqualTo("CRM_COMPROMISE_SIGNED");
    }

    /**
     * EX-CRM-079 : l'agence a publié son workflow quand le mandat de location suivait les étapes de
     * la vente. Elle le garde, peut le republier ; en le désactivant elle revient au parcours
     * standard, et ses dossiers reçoivent l'étape qui remplace la leur.
     */
    @Test
    @SuppressWarnings("unchecked")
    void agencyWithItsOwnWorkflow_keepsIt_thenIsResumedWhenItGoesBackToStandard() throws Exception {
        // Le workflow d'avant : celui du mandat de vente, posé sur le mandat de location.
        JsonNode former =
                json(
                        mockMvc.perform(as(post(WORKFLOWS + "/from-system/" + SALE), A, "ADMIN"))
                                .andExpect(status().isCreated()));
        JsonNode draft =
                json(
                        mockMvc.perform(as(post(WORKFLOWS + "/from-system/" + RENT), A, "ADMIN"))
                                .andExpect(status().isCreated()));
        long id = draft.get("id").asLong();
        Map<String, Object> body = asMap(draft);
        Map<String, Object> old = asMap(former);
        body.put("statesJson", old.get("statesJson"));
        body.put("transitionsJson", old.get("transitionsJson"));
        body.put("finalStates", old.get("finalStates"));
        send(as(put(WORKFLOWS + "/" + id), A, "ADMIN"), body).andExpect(status().isOk());
        mockMvc.perform(as(post(WORKFLOWS + "/" + id + "/publish"), A, "ADMIN"))
                .andExpect(status().isOk());
        mockMvc.perform(as(post(WORKFLOWS + "/" + id + "/activate"), A, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(true));

        // Un statut d'un autre type reste refusé à la publication.
        JsonNode wrong =
                json(
                        mockMvc.perform(as(post(WORKFLOWS + "/from-system/" + RENT), A, "ADMIN"))
                                .andExpect(status().isCreated()));
        Map<String, Object> wrongBody = asMap(wrong);
        List<Map<String, Object>> states =
                new ArrayList<>((List<Map<String, Object>>) wrongBody.get("statesJson"));
        states.add(Map.of("stateCode", "B2B_NEW", "stateName", "Nouvelle demande"));
        wrongBody.put("statesJson", states);
        send(as(put(WORKFLOWS + "/" + wrong.get("id").asLong()), A, "ADMIN"), wrongBody)
                .andExpect(status().isOk());
        mockMvc.perform(
                        as(
                                post(WORKFLOWS + "/" + wrong.get("id").asLong() + "/publish"),
                                A,
                                "ADMIN"))
                .andExpect(status().isBadRequest());

        // Ses dossiers suivent son workflow : offre, puis compromis.
        long compromise = mandate(A, RENT);
        long listed = mandate(A, RENT);
        for (String next :
                List.of(
                        "CRM_MANDATE_SIGNED",
                        "CRM_LISTED",
                        "CRM_OFFER_RECEIVED",
                        "CRM_COMPROMISE_SIGNED")) {
            move(A, compromise, next).andExpect(status().isOk());
        }
        move(A, listed, "CRM_MANDATE_SIGNED").andExpect(status().isOk());
        move(A, listed, "CRM_LISTED").andExpect(status().isOk());
        assertThat(codes(view(A, listed).get("transitions")))
                .contains("CRM_OFFER_RECEIVED")
                .doesNotContain("CRM_APPLICATION_RECEIVED");
        move(A, listed, "CRM_APPLICATION_RECEIVED").andExpect(status().isBadRequest());
        // L'autre agence, au parcours standard, n'est pas concernée.
        long other = mandate(B, RENT);
        assertThat(codes(view(B, other).get("steps"))).contains("CRM_APPLICATION_RECEIVED");

        // Retour au parcours standard : réservé à l'administrateur de l'agence.
        mockMvc.perform(as(post(WORKFLOWS + "/" + id + "/deactivate"), A, "AGENT"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post(WORKFLOWS + "/" + id + "/deactivate"), B, "ADMIN"))
                .andExpect(status().isNotFound());
        assertThat(code(compromise)).isEqualTo("CRM_COMPROMISE_SIGNED");
        mockMvc.perform(as(post(WORKFLOWS + "/" + id + "/deactivate"), A, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));

        assertThat(code(compromise)).isEqualTo("CRM_LANDLORD_APPROVED");
        assertThat(code(listed)).isEqualTo("CRM_LISTED");
        List<DossierStatusHistory> lines =
                history.findByOrgIdAndDossierId(A, compromise).stream()
                        .filter(h -> RetiredStatusRepriseService.ACTOR.equals(h.getUserId()))
                        .toList();
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).getFromCode()).isEqualTo("CRM_COMPROMISE_SIGNED");
        assertThat(lines.get(0).getToCode()).isEqualTo("CRM_LANDLORD_APPROVED");
        assertThat(lines.get(0).getFromStatus()).isEqualTo(lines.get(0).getToStatus());
        assertThat(lines.get(0).getReason()).isEqualTo(RetiredStatusRepriseService.REASON);
        // Le dossier n'est pas bloqué : il poursuit vers le bail.
        assertThat(codes(view(A, compromise).get("transitions"))).contains("CRM_LEASE_SIGNED");
        move(A, compromise, "CRM_LEASE_SIGNED").andExpect(status().isOk());

        // Rejouer ne reprend rien une seconde fois.
        mockMvc.perform(as(post(WORKFLOWS + "/" + id + "/deactivate"), A, "ADMIN"))
                .andExpect(status().isOk());
        assertThat(
                        history.findByOrgIdAndDossierId(A, compromise).stream()
                                .filter(
                                        h ->
                                                RetiredStatusRepriseService.ACTOR.equals(
                                                        h.getUserId())))
                .hasSize(1);
    }
}
