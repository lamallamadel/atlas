package com.example.backend.program;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.LotReservation;
import com.example.backend.entity.RealEstateProgram;
import com.example.backend.entity.enums.LotStatus;
import com.example.backend.entity.enums.ReservationStatus;
import com.example.backend.repository.LotReservationRepository;
import com.example.backend.repository.ProgramLotRepository;
import com.example.backend.repository.RealEstateProgramRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : programmes neufs ({@code /api/v1/programs}), lots d'un programme et réservations ({@code
 * /api/v1/lots/{lotId}/reservations}). Membres de l'agence ; module « neuf ». Une réservation non
 * confirmée expire après 7 jours et libère le lot.
 */
@BackendE2ETest
class ProgramActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-NEUF-A";
    private static final String B = "ORG-NEUF-B";

    @Autowired private AgencyStates agencies;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private RealEstateProgramRepository programs;
    @Autowired private ProgramLotRepository lots;
    @Autowired private LotReservationRepository reservations;
    @PersistenceContext private EntityManager entityManager;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, role.toLowerCase() + "-" + org, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private long id(ResultActions r) throws Exception {
        return objectMapper
                .readTree(r.andReturn().getResponse().getContentAsString())
                .get("id")
                .asLong();
    }

    private long program(String org) throws Exception {
        return id(
                send(
                                as(post("/api/v1/programs"), org, "AGENT"),
                                Map.of("name", "Résidence Marina", "city", "Tanger"))
                        .andExpect(status().is2xxSuccessful()));
    }

    private long lot(String org, long program, String number, int price) throws Exception {
        return id(
                send(
                                as(post("/api/v1/programs/" + program + "/lots"), org, "AGENT"),
                                Map.of("lotNumber", number, "type", "APARTMENT", "price", price))
                        .andExpect(status().is2xxSuccessful()));
    }

    private long dossier(String org) {
        Dossier d = data.dossierBuilder().withOrgId(org).withLeadName("Acheteur neuf").persist();
        return d.getId();
    }

    private ResultActions reserve(String org, long lot, long dossier) throws Exception {
        return send(
                as(post("/api/v1/lots/" + lot + "/reservations"), org, "AGENT"),
                Map.of("dossierId", dossier, "depositAmount", 20000));
    }

    private void clearSession() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void aLotIsReservedThenSoldAndTheProgramCountsFollow() throws Exception {
        long program = program(A);
        long l1 = lot(A, program, "A1", 900000);
        lot(A, program, "A2", 750000);
        long reservation = id(reserve(A, l1, dossier(A)).andExpect(status().is2xxSuccessful()));

        clearSession();
        RealEstateProgram p = programs.findById(program).orElseThrow();
        assertThat(p.getTotalLots()).isEqualTo(2);
        assertThat(p.getAvailableLots()).isEqualTo(1);
        assertThat(p.getMinPrice()).isEqualByComparingTo("750000");
        assertThat(lots.findById(l1).orElseThrow().getStatus()).isEqualTo(LotStatus.RESERVED);

        mockMvc.perform(
                        as(
                                post(
                                        "/api/v1/lots/"
                                                + l1
                                                + "/reservations/"
                                                + reservation
                                                + "/confirm"),
                                A,
                                "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        clearSession();
        assertThat(lots.findById(l1).orElseThrow().getStatus()).isEqualTo(LotStatus.SOLD);
    }

    @Test
    void aPendingReservationIsCancelled_theLotIsFreeAgain_andTheBuyerIsNamed() throws Exception {
        long program = program(A);
        long l1 = lot(A, program, "B1", 640000);
        long reservation = id(reserve(A, l1, dossier(A)).andExpect(status().is2xxSuccessful()));
        String base = "/api/v1/lots/" + l1 + "/reservations";

        // L'écran montre à qui le lot est réservé.
        mockMvc.perform(as(get(base), A, "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].dossierName").value("Acheteur neuf"));

        clearSession();
        // Autre agence : 404 ; lecture seule : 402.
        mockMvc.perform(as(post(base + "/" + reservation + "/cancel"), B, "ADMIN"))
                .andExpect(status().isNotFound());
        agencies.readOnly(A);
        mockMvc.perform(as(post(base + "/" + reservation + "/cancel"), A, "AGENT"))
                .andExpect(status().isPaymentRequired());
        agencies.active(A);

        mockMvc.perform(as(post(base + "/" + reservation + "/cancel"), A, "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        clearSession();
        assertThat(lots.findById(l1).orElseThrow().getStatus()).isEqualTo(LotStatus.AVAILABLE);
        assertThat(programs.findById(program).orElseThrow().getAvailableLots()).isEqualTo(1);
        // Rejouée : plus en attente.
        mockMvc.perform(as(post(base + "/" + reservation + "/cancel"), A, "AGENT"))
                .andExpect(status().isConflict());
        // Le lot se réserve de nouveau.
        reserve(A, l1, dossier(A)).andExpect(status().is2xxSuccessful());
    }

    @Test
    void aTakenLotOrAReplayedConfirmationIsAConflict() throws Exception {
        long l1 = lot(A, program(A), "B1", 600000);
        long reservation = id(reserve(A, l1, dossier(A)).andExpect(status().is2xxSuccessful()));
        reserve(A, l1, dossier(A)).andExpect(status().isConflict());

        String confirm = "/api/v1/lots/" + l1 + "/reservations/" + reservation + "/confirm";
        mockMvc.perform(as(post(confirm), A, "AGENT")).andExpect(status().isOk());
        mockMvc.perform(as(post(confirm), A, "AGENT")).andExpect(status().isConflict());
        reserve(A, l1, dossier(A)).andExpect(status().isConflict());
        clearSession();
        assertThat(reservations.findByLotId(l1)).hasSize(1);
    }

    @Test
    void anExpiredReservationFreesTheLotAndCanNoLongerBeConfirmed() throws Exception {
        long program = program(A);
        long l1 = lot(A, program, "C1", 500000);
        long old = id(reserve(A, l1, dossier(A)).andExpect(status().is2xxSuccessful()));
        clearSession();
        LotReservation expired = reservations.findById(old).orElseThrow();
        expired.setExpiryDate(LocalDateTime.now().minusDays(1));
        reservations.save(expired);
        clearSession();

        mockMvc.perform(
                        as(
                                post("/api/v1/lots/" + l1 + "/reservations/" + old + "/confirm"),
                                A,
                                "AGENT"))
                .andExpect(status().isConflict());
        reserve(A, l1, dossier(A)).andExpect(status().is2xxSuccessful());

        clearSession();
        assertThat(reservations.findById(old).orElseThrow().getStatus())
                .isEqualTo(ReservationStatus.CANCELLED);
        assertThat(programs.findById(program).orElseThrow().getAvailableLots()).isZero();
    }

    @Test
    void aReservationIsConfirmedOnlyThroughItsOwnLot() throws Exception {
        long program = program(A);
        long l1 = lot(A, program, "D1", 500000);
        long l2 = lot(A, program, "D2", 500000);
        long reservation = id(reserve(A, l1, dossier(A)).andExpect(status().is2xxSuccessful()));

        mockMvc.perform(
                        as(
                                post(
                                        "/api/v1/lots/"
                                                + l2
                                                + "/reservations/"
                                                + reservation
                                                + "/confirm"),
                                A,
                                "AGENT"))
                .andExpect(status().isNotFound());
        clearSession();
        assertThat(lots.findById(l1).orElseThrow().getStatus()).isEqualTo(LotStatus.RESERVED);
    }

    @Test
    void invalidRequestsAreRefused() throws Exception {
        send(as(post("/api/v1/programs"), A, "AGENT"), Map.of("city", "Tanger"))
                .andExpect(status().isBadRequest());
        long program = program(A);
        send(
                        as(post("/api/v1/programs/" + program + "/lots"), A, "AGENT"),
                        Map.of("lotNumber", "X", "type", "APARTMENT"))
                .andExpect(status().isBadRequest());
        long l1 = lot(A, program, "E1", 400000);
        send(as(post("/api/v1/lots/" + l1 + "/reservations"), A, "AGENT"), Map.of())
                .andExpect(status().isBadRequest());
        clearSession();
        assertThat(lots.findById(l1).orElseThrow().getStatus()).isEqualTo(LotStatus.AVAILABLE);
    }

    @Test
    void anotherAgencyNeitherAddsLotsNorReserves() throws Exception {
        long program = program(A);
        long l1 = lot(A, program, "F1", 400000);
        long reservation = id(reserve(A, l1, dossier(A)).andExpect(status().is2xxSuccessful()));
        clearSession();

        send(
                        as(post("/api/v1/programs/" + program + "/lots"), B, "ADMIN"),
                        Map.of("lotNumber", "PIRATE", "type", "APARTMENT", "price", 1))
                .andExpect(status().isNotFound());
        reserve(B, l1, dossier(B)).andExpect(status().isNotFound());
        mockMvc.perform(
                        as(
                                post(
                                        "/api/v1/lots/"
                                                + l1
                                                + "/reservations/"
                                                + reservation
                                                + "/confirm"),
                                B,
                                "ADMIN"))
                .andExpect(status().isNotFound());
        // dossier d'une autre agence pour un lot de A
        long l2 = lot(A, program, "F2", 400000);
        reserve(A, l2, dossier(B)).andExpect(status().isNotFound());

        clearSession();
        assertThat(programs.findById(program).orElseThrow().getTotalLots()).isEqualTo(2);
        assertThat(lots.findById(l1).orElseThrow().getStatus()).isEqualTo(LotStatus.RESERVED);
    }

    @Test
    void ownersReadOnlyAgenciesAndModuleOffChangeNothing() throws Exception {
        long program = program(A);
        send(as(post("/api/v1/programs"), A, "OWNER"), Map.of("name", "Propriétaire"))
                .andExpect(status().isForbidden());

        agencies.readOnly(A);
        send(as(post("/api/v1/programs"), A, "AGENT"), Map.of("name", "Lecture"))
                .andExpect(status().isPaymentRequired());
        send(
                        as(post("/api/v1/programs/" + program + "/lots"), A, "AGENT"),
                        Map.of("lotNumber", "G1", "type", "APARTMENT", "price", 1))
                .andExpect(status().isPaymentRequired());

        agencies.active(A);
        agencies.moduleOff(A, Feature.MODULE_NEUF);
        try {
            send(as(post("/api/v1/programs"), A, "AGENT"), Map.of("name", "Coupé"))
                    .andExpect(status().isForbidden());
        } finally {
            agencies.moduleOn(A, Feature.MODULE_NEUF);
        }
        clearSession();
        assertThat(programs.findById(program).orElseThrow().getTotalLots()).isZero();
    }
}
