package com.example.backend.calls;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.calls.CallLogService.CallRequest;
import com.example.backend.calls.CallLogService.CallView;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.TaskEntity;
import com.example.backend.learning.ConversionFeatures;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.TaskRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** Appels notés : issue, durée, note, rappel en tâche, et premier contact pour les analyses. */
@BackendE2ETest
class CallLogBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "appels-agence";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private CallLogService calls;
    @Autowired private ActivityRepository activities;
    @Autowired private TaskRepository tasks;
    @Autowired private DossierRepository dossiers;
    @Autowired private ConversionFeatures features;

    private Dossier dossier;

    @BeforeEach
    void setUp() {
        dossier =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Karim Alaoui")
                        .withLeadPhone("+212611223344")
                        .persist();
        TenantContext.setOrgId(ORG);
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private CallRequest call(String outcome, Integer minutes, String note) {
        return new CallRequest(outcome, null, null, minutes, note, null, null);
    }

    @Test
    void anAnsweredCallIsKeptWithItsDurationAndNote() {
        CallView v = calls.log(dossier.getId(), call("answered", 6, "  Intéressé par le T3.  "));

        assertThat(v.outcome()).isEqualTo("ANSWERED");
        assertThat(v.outcomeLabel()).isEqualTo("Joint");
        assertThat(v.direction()).isEqualTo("OUTBOUND");
        assertThat(v.channel()).isEqualTo("PHONE");
        assertThat(v.durationMinutes()).isEqualTo(6);
        assertThat(v.note()).isEqualTo("Intéressé par le T3.");
        assertThat(v.taskId()).isNull();
        ActivityEntity a = activities.findById(v.id()).orElseThrow();
        assertThat(a.getContent()).isEqualTo("Appel sortant : joint, 6 min. Intéressé par le T3.");
        assertThat(calls.forDossier(dossier.getId()))
                .extracting(CallView::id)
                .containsExactly(v.id());
    }

    @Test
    void anUnansweredWhatsAppCallKeepsNoDuration() {
        CallView v =
                calls.log(
                        dossier.getId(),
                        new CallRequest("NO_ANSWER", "INBOUND", "WHATSAPP", 4, null, null, null));

        assertThat(v.durationMinutes()).isNull();
        assertThat(activities.findById(v.id()).orElseThrow().getContent())
                .isEqualTo("Appel reçu (WhatsApp) : pas de réponse.");
    }

    @Test
    void aCallbackBecomesATaskForTheAgent() {
        LocalDateTime now = LocalDateTime.now();
        CallView v =
                calls.log(
                        dossier.getId(),
                        new CallRequest(
                                "VOICEMAIL",
                                null,
                                null,
                                null,
                                "Message laissé",
                                null,
                                now.plusDays(1)),
                        now);

        assertThat(v.taskId()).isNotNull();
        TaskEntity t = tasks.findById(v.taskId()).orElseThrow();
        assertThat(t.getTitle()).isEqualTo("Rappeler Karim Alaoui");
        assertThat(t.getDueDate()).isEqualTo(now.plusDays(1));
        assertThat(t.getDossierId()).isEqualTo(dossier.getId());
        assertThat(v.callbackAt()).isEqualTo(now.plusDays(1));
    }

    @Test
    void aCallCountsAsFirstContactAndIsNeverDatedBeforeTheDossier() {
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken("agent-1", "n/a", List.of()));
        try {
            LocalDateTime now = LocalDateTime.now();
            Dossier d = dossiers.findById(dossier.getId()).orElseThrow();
            // L'agent suit le dossier : il fait partie de l'équipe, son nom s'affiche.
            d.setAssignedTo("agent-1");
            d.setAssignedToName("Salma");
            d = dossiers.save(d);
            // Noté après coup avec une heure antérieure à l'arrivée : ramené à l'arrivée.
            CallView v =
                    calls.log(
                            d.getId(),
                            new CallRequest(
                                    "ANSWERED", null, null, 3, null, now.minusHours(2), null),
                            now);

            assertThat(v.calledAt()).isAfterOrEqualTo(d.getCreatedAt().withNano(0).withSecond(0));
            assertThat(v.by()).isEqualTo("Salma");
            var f = features.extract(dossiers.findById(d.getId()).orElseThrow());
            assertThat(f.get("contacted_in_window")).isEqualTo(1.0);
            assertThat(f.get("first_contact_minutes")).isLessThanOrEqualTo(1.0);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /** L'heure vient du serveur : un appareil dont le fuseau n'est pas à jour note quand même. */
    @Test
    void anUntouchedTimeIsCountedBackFromTheServerClock() throws Exception {
        LocalDateTime now = LocalDateTime.now().plusHours(3);

        CallView v = calls.log(dossier.getId(), ago(10), now);

        assertThat(v.calledAt()).isEqualTo(now.minusMinutes(10));
        for (int wrong : new int[] {-2, 7 * 24 * 60 + 1}) {
            assertThatThrownBy(() -> calls.log(dossier.getId(), ago(wrong), now))
                    .hasMessageContaining("INVALID_TIME");
        }
        TenantContext.clear();
        mockMvc.perform(
                        post("/api/v1/dossiers/" + dossier.getId() + "/calls")
                                .header(TENANT_HEADER, ORG)
                                .with(jwtWithRoles(ORG, "PRO"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"outcome\":\"BUSY\",\"minutesAgo\":0}"))
                .andExpect(status().isCreated());
    }

    private CallRequest ago(int minutes) {
        return new CallRequest("ANSWERED", null, null, 2, null, null, null, minutes);
    }

    @Test
    void refusesWhatCannotBeACall() {
        LocalDateTime now = LocalDateTime.now();
        assertThatThrownBy(() -> calls.log(dossier.getId(), call(null, null, null)))
                .hasMessageContaining("INVALID_OUTCOME");
        assertThatThrownBy(() -> calls.log(dossier.getId(), call("PERDU", null, null)))
                .hasMessageContaining("INVALID_OUTCOME");
        assertThatThrownBy(() -> calls.log(dossier.getId(), call("ANSWERED", 900, null)))
                .hasMessageContaining("INVALID_DURATION");
        assertThatThrownBy(
                        () ->
                                calls.log(
                                        dossier.getId(),
                                        new CallRequest(
                                                "ANSWERED",
                                                null,
                                                null,
                                                2,
                                                null,
                                                now.plusHours(2),
                                                null),
                                        now))
                .hasMessageContaining("INVALID_TIME");
        assertThatThrownBy(
                        () ->
                                calls.log(
                                        dossier.getId(),
                                        new CallRequest(
                                                "ANSWERED",
                                                null,
                                                null,
                                                2,
                                                null,
                                                now.minusDays(10),
                                                null),
                                        now))
                .hasMessageContaining("INVALID_TIME");
        assertThatThrownBy(
                        () ->
                                calls.log(
                                        dossier.getId(),
                                        new CallRequest(
                                                "BUSY",
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                now.minusHours(1)),
                                        now))
                .hasMessageContaining("INVALID_CALLBACK");
    }

    @Test
    void agencyMembersOnlyAndOnlyTheirOwnDossiers() throws Exception {
        TenantContext.clear();
        String body = "{\"outcome\":\"ANSWERED\",\"durationMinutes\":5}";
        mockMvc.perform(
                        post("/api/v1/dossiers/" + dossier.getId() + "/calls")
                                .header(TENANT_HEADER, ORG)
                                .with(jwtWithRoles(ORG, "PRO"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.outcomeLabel").value("Joint"));
        mockMvc.perform(
                        get("/api/v1/dossiers/" + dossier.getId() + "/calls")
                                .header(TENANT_HEADER, ORG)
                                .with(jwtWithRoles(ORG, "PRO")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].durationMinutes").value(5));
        mockMvc.perform(
                        post("/api/v1/dossiers/" + dossier.getId() + "/calls")
                                .header(TENANT_HEADER, "autre-agence")
                                .with(jwtWithRoles("autre-agence", "PRO"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isNotFound());
    }
}
