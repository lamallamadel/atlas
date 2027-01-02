package com.example.backend.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/** Paramètres → Profil : compte de l'utilisateur connecté et nom de son agence. */
@BackendE2ETest
class AccountBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "compte-agence";

    @org.springframework.beans.factory.annotation.Value("${atlas.portal.platform-org-id:ORG-001}")
    private String platformOrg;

    /** PNG 1×1 valide (signature vérifiée par le serveur). */
    private static final byte[] PNG =
            java.util.Base64.getDecoder()
                    .decode(
                            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");

    @Autowired private OrganizationRepository organizations;
    @Autowired private UserProfileRepository profiles;
    @Autowired private DossierRepository dossiers;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private com.example.backend.voice.VoiceProviderConfigRepository voiceConfigs;
    @Autowired private com.example.backend.billing.AgencySubscriptionRepository subscriptions;
    @Autowired private com.example.backend.support.AgencyStates agencyStates;

    @Autowired private OnboardingFunnel funnel;
    @Autowired private io.micrometer.core.instrument.MeterRegistry meters;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @AfterEach
    void cleanUp() {
        voiceConfigs.findByOrgId(ORG).ifPresent(voiceConfigs::delete);
        subscriptions.findByOrgId(ORG).ifPresent(subscriptions::delete);
        organizations.findByOrgId(ORG).ifPresent(organizations::delete);
        profiles.deleteAll(profiles.findByOrgId(ORG));
    }

    private <B extends AbstractMockHttpServletRequestBuilder<B>> B as(
            B b, String sub, String role) {
        return b.header(TENANT_HEADER, ORG).with(jwtAs(ORG, sub, role));
    }

    private ResultActions json(MockHttpServletRequestBuilder b, String body) throws Exception {
        return mockMvc.perform(b.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private MockMultipartHttpServletRequestBuilder upload(
            String url, byte[] bytes, String type) {
        return multipart(HttpMethod.PUT, url)
                .file(new MockMultipartFile("file", "image", type, bytes));
    }

    // ── Mise en route (docs/PLAN_AUTH_ONBOARDING.md, phase 2) ─────────────────────

    @Test
    void anAdminWithoutCityOrPhoneIsAskedForTheAgencyInformationUntilTheyAreSaved()
            throws Exception {
        agency(false);

        mockMvc.perform(as(get("/api/v1/me"), "u-admin", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboarding.persona").value("AGENCY_ADMIN"))
                .andExpect(jsonPath("$.onboarding.pending[0]").value("AGENCY_INFO"))
                .andExpect(jsonPath("$.onboarding.next").value("/pro/mise-en-route"));
        // Un agent de la même agence n'a rien à faire : l'étape est celle de l'administrateur.
        mockMvc.perform(as(get("/api/v1/me"), "u-agent", "PRO"))
                .andExpect(jsonPath("$.onboarding.persona").value("AGENCY_MEMBER"))
                .andExpect(jsonPath("$.onboarding.pending").isEmpty());

        json(
                        as(put("/api/v1/agency/identity"), "u-admin", "ADMIN"),
                        "{\"name\":\"Agence du Port\",\"city\":\"Tanger\","
                                + "\"phone\":\"+212 5 39 00 00 00\"}")
                .andExpect(status().isOk());

        mockMvc.perform(as(get("/api/v1/me"), "u-admin", "ADMIN"))
                .andExpect(jsonPath("$.onboarding.pending").isEmpty())
                .andExpect(jsonPath("$.onboarding.next").doesNotExist());
    }

    @Test
    void withTwilioCallsAMemberWithoutAPhoneMustGiveOne() throws Exception {
        agency(false);
        com.example.backend.voice.VoiceProviderConfig voice =
                new com.example.backend.voice.VoiceProviderConfig();
        voice.setOrgId(ORG);
        voice.setAccountSid("AC00000000000000000000000000000000");
        voice.setAuthToken("secret");
        voice.setCallerNumber("+212500000000");
        voice.setEnabled(true);
        voiceConfigs.save(voice);

        mockMvc.perform(as(get("/api/v1/me"), "u-agent", "PRO"))
                .andExpect(jsonPath("$.onboarding.pending[0]").value("PROFILE_PHONE"));

        json(as(put("/api/v1/me"), "u-agent", "PRO"), "{\"phone\":\"+212 6 61 23 45 67\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboarding.pending").isEmpty());
    }

    /** Abandons : étape comptée une fois ; une agence de 10 jours incomplète est « pending ». */
    @Test
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void theAgencyStepIsCountedOnceAndOldIncompleteAgenciesArePending() throws Exception {
        agency(false);
        jdbc.update(
                "update organization set created_at = ? where org_id = ?",
                java.time.LocalDateTime.now().minusDays(10),
                ORG);
        funnel.refresh();
        double pending = agencies("pending");
        double complete = agencies("complete");
        double done = stepDone();

        String body =
                "{\"name\":\"Agence du Port\",\"city\":\"Tanger\",\"phone\":\"+212539000000\"}";
        json(as(put("/api/v1/agency/identity"), "u-admin", "ADMIN"), body)
                .andExpect(status().isOk());
        json(as(put("/api/v1/agency/identity"), "u-admin", "ADMIN"), body)
                .andExpect(status().isOk());
        funnel.refresh();

        assertThat(stepDone()).isEqualTo(done + 1);
        assertThat(agencies("pending")).isEqualTo(pending - 1);
        assertThat(agencies("complete")).isEqualTo(complete + 1);
    }

    private double agencies(String state) {
        return meters.get("onboarding_agencies").tag("state", state).gauge().value();
    }

    private double stepDone() {
        io.micrometer.core.instrument.Counter counter =
                meters.find("onboarding_step_done_total").tag("step", "AGENCY_INFO").counter();
        return counter == null ? 0 : counter.count();
    }

    @Test
    void aReadOnlyAgencyOrTheAtlasTeamIsNeverHeldByTheOnboarding() throws Exception {
        agency(false);
        agencyStates.readOnly(ORG);

        // Lecture seule : l'étape ne pourrait pas être enregistrée (402), elle n'est pas imposée.
        mockMvc.perform(as(get("/api/v1/me"), "u-admin", "ADMIN"))
                .andExpect(jsonPath("$.onboarding.persona").value("AGENCY_ADMIN"))
                .andExpect(jsonPath("$.onboarding.pending").isEmpty());
        mockMvc.perform(as(get("/api/v1/me"), "u-atlas", "SUPER_ADMIN"))
                .andExpect(jsonPath("$.onboarding.persona").value("PLATFORM"))
                .andExpect(jsonPath("$.onboarding.pending").isEmpty());
    }

    @Test
    void anAgentEditsTheirProfessionalPhoneAndPresentation() throws Exception {
        json(
                        as(put("/api/v1/me"), "u-agent", "PRO"),
                        "{\"phone\":\" +212 6 61  23 45 67 \",\"bio\":\" Spécialiste de"
                                + " Malabata. \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+212 6 61 23 45 67"))
                .andExpect(jsonPath("$.bio").value("Spécialiste de Malabata."))
                .andExpect(jsonPath("$.hasPhoto").value(false));

        mockMvc.perform(as(get("/api/v1/me"), "u-agent", "PRO"))
                .andExpect(jsonPath("$.phone").value("+212 6 61 23 45 67"));
        // Le profil d'un collègue est distinct.
        mockMvc.perform(as(get("/api/v1/me"), "u-other", "PRO"))
                .andExpect(jsonPath("$.bio").doesNotExist());

        json(as(put("/api/v1/me"), "u-agent", "PRO"), "{\"phone\":\"06\"}")
                .andExpect(status().isBadRequest());
        json(as(put("/api/v1/me"), "u-agent", "PRO"), "{\"bio\":\"" + "x".repeat(601) + "\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void aPhotoIsUploadedReadAndRemoved() throws Exception {
        mockMvc.perform(as(upload("/api/v1/me/photo", PNG, "image/png"), "u-agent", "PRO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasPhoto").value(true));
        mockMvc.perform(as(get("/api/v1/me/photo"), "u-agent", "PRO"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(PNG));
        // Un manager voit la photo d'un membre ; sans photo, 404.
        mockMvc.perform(as(get("/api/v1/agency/members/u-agent/photo"), "u-man", "MANAGER"))
                .andExpect(status().isOk());
        mockMvc.perform(as(get("/api/v1/agency/members/u-none/photo"), "u-man", "MANAGER"))
                .andExpect(status().isNotFound());

        mockMvc.perform(as(delete("/api/v1/me/photo"), "u-agent", "PRO"))
                .andExpect(jsonPath("$.hasPhoto").value(false));
        mockMvc.perform(as(get("/api/v1/me/photo"), "u-agent", "PRO"))
                .andExpect(status().isNotFound());
    }

    @Test
    void aFileThatIsNotAnImageIsRefused() throws Exception {
        mockMvc.perform(
                        as(
                                upload("/api/v1/me/photo", "<svg/>".getBytes(), "image/png"),
                                "u-agent",
                                "PRO"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(upload("/api/v1/me/photo", PNG, "image/svg+xml"), "u-agent", "PRO"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aManagerEditsTheAgencyContactDetailsAndLogo() throws Exception {
        agency(false);
        json(
                        as(put("/api/v1/agency/identity"), "u-man", "MANAGER"),
                        "{\"name\":\" Agence du Port \",\"addressLine\":\"12, avenue Mohammed"
                                + " VI\",\"city\":\"Tanger\",\"phone\":\"0539 00 11 22\","
                                + "\"email\":\"Contact@Port.MA\",\"website\":\"port.ma\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Agence du Port"))
                .andExpect(jsonPath("$.city").value("Tanger"))
                .andExpect(jsonPath("$.phone").value("0539 00 11 22"))
                .andExpect(jsonPath("$.email").value("contact@port.ma"))
                .andExpect(jsonPath("$.website").value("https://port.ma"))
                .andExpect(jsonPath("$.canEdit").value(true));

        mockMvc.perform(
                        as(
                                upload("/api/v1/agency/identity/logo", PNG, "image/png"),
                                "u-man",
                                "MANAGER"))
                .andExpect(jsonPath("$.hasLogo").value(true));
        mockMvc.perform(as(get("/api/v1/agency/identity/logo"), "u-agent", "PRO"))
                .andExpect(status().isOk())
                .andExpect(content().bytes(PNG));
        mockMvc.perform(as(get("/api/v1/me"), "u-agent", "PRO"))
                .andExpect(jsonPath("$.agencyName").value("Agence du Port"));

        json(as(put("/api/v1/agency/identity"), "u-man", "MANAGER"), "{\"name\":\"  \"}")
                .andExpect(status().isBadRequest());
        json(
                        as(put("/api/v1/agency/identity"), "u-man", "MANAGER"),
                        "{\"name\":\"A\",\"email\":\"pas-un-email\"}")
                .andExpect(status().isBadRequest());
        json(
                        as(put("/api/v1/agency/identity"), "u-man", "MANAGER"),
                        "{\"name\":\"A\",\"website\":\"javascript:alert(1)\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void anAgentReadsButCannotEditTheAgency() throws Exception {
        agency(true);
        mockMvc.perform(as(get("/api/v1/agency/identity"), "u-agent", "PRO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Agence du Port"))
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.canEdit").value(false));
        json(as(put("/api/v1/agency/identity"), "u-agent", "PRO"), "{\"name\":\"Autre\"}")
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        as(
                                upload("/api/v1/agency/identity/logo", PNG, "image/png"),
                                "u-agent",
                                "PRO"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(get("/api/v1/agency/members/summary"), "u-agent", "PRO"))
                .andExpect(status().isForbidden());
    }

    @Test
    void theTeamSummaryCountsOpenDossiersPerAgent() throws Exception {
        assign("u-salma", DossierStatus.NEW);
        assign("u-salma", DossierStatus.QUALIFIED);
        assign("u-salma", DossierStatus.WON);
        assign("u-karim", DossierStatus.LOST);
        mockMvc.perform(as(upload("/api/v1/me/photo", PNG, "image/png"), "u-amine", "PRO"))
                .andExpect(status().isOk());

        mockMvc.perform(as(get("/api/v1/agency/members/summary"), "u-man", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.userId=='u-salma')].openDossiers").value(2))
                // Un agent sans dossier en cours n'a pas de ligne : la page affiche 0.
                .andExpect(jsonPath("$[?(@.userId=='u-karim')]").isEmpty())
                .andExpect(jsonPath("$[?(@.userId=='u-amine')].hasPhoto").value(true));
    }

    private void assign(String userId, DossierStatus status) {
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Client " + userId)
                        .withStatus(status)
                        .persist();
        d.setAssignedTo(userId);
        dossiers.save(d);
    }

    private void agency(boolean verified) {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(ORG);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Agence du Port");
        o.setVerified(verified);
        organizations.save(o);
    }

    private static Jwt token(String sub, String role, Map<String, Object> claims) {
        Jwt.Builder b =
                Jwt.withTokenValue("mock-token-" + ORG)
                        .header("alg", "none")
                        .claim("sub", sub)
                        .claim("org_id", ORG)
                        .claim("roles", List.of(role))
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(3600));
        claims.forEach(b::claim);
        return b.build();
    }

    @Test
    void aManagerSeesTheirNameContactsRoleAndAgency() throws Exception {
        agency(true);
        Jwt jwt =
                token(
                        "u-samira",
                        "MANAGER",
                        Map.of(
                                "name", "Samira Bennis",
                                "given_name", "Samira",
                                "family_name", "Bennis",
                                "email", "samira@port.ma",
                                "phone_number", "+212 6 61 00 00 00"));

        mockMvc.perform(
                        get("/api/v1/me")
                                .header(TENANT_HEADER, ORG)
                                .with(
                                        jwt().jwt(jwt)
                                                .authorities(
                                                        new SimpleGrantedAuthority(
                                                                "ROLE_MANAGER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("u-samira"))
                .andExpect(jsonPath("$.name").value("Samira Bennis"))
                .andExpect(jsonPath("$.firstName").value("Samira"))
                .andExpect(jsonPath("$.lastName").value("Bennis"))
                .andExpect(jsonPath("$.email").value("samira@port.ma"))
                .andExpect(jsonPath("$.phone").value("+212 6 61 00 00 00"))
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.roleLabel").value("Manager"))
                .andExpect(jsonPath("$.orgId").value(ORG))
                .andExpect(jsonPath("$.agencyName").value("Agence du Port"))
                .andExpect(jsonPath("$.agencyVerified").value(true));
    }

    @Test
    void anAgentWithoutOrganizationRowGetsTheOrgIdAsAgencyName() throws Exception {
        mockMvc.perform(
                        get("/api/v1/me")
                                .header(TENANT_HEADER, ORG)
                                .with(
                                        jwt().jwt(token("u-agent", "PRO", Map.of()))
                                                .authorities(
                                                        new SimpleGrantedAuthority("ROLE_PRO"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("u-agent"))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.role").value("AGENT"))
                .andExpect(jsonPath("$.agencyName").value(ORG))
                .andExpect(jsonPath("$.agencyVerified").value(false));
    }

    /** L'écran ne demande les demandes de démo que pour l'organisation de l'équipe Atlas. */
    @Test
    void onlyThePlatformOrganizationIsTheAtlasTeam() throws Exception {
        for (String org : List.of(ORG, platformOrg)) {
            mockMvc.perform(
                            get("/api/v1/me")
                                    .header(TENANT_HEADER, org)
                                    .with(asUser(org, "u-admin", "ADMIN")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.atlasTeam").value(org.equals(platformOrg)));
        }
    }

    @Test
    void aPrivateOwnerIsRejected() throws Exception {
        mockMvc.perform(
                        get("/api/v1/me")
                                .header(TENANT_HEADER, ORG)
                                .with(
                                        jwt().jwt(token("u-owner", "OWNER", Map.of()))
                                                .authorities(
                                                        new SimpleGrantedAuthority("ROLE_OWNER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void anAnonymousVisitorMustSignIn() throws Exception {
        mockMvc.perform(get("/api/v1/me").header(TENANT_HEADER, ORG))
                .andExpect(status().isUnauthorized());
    }
}
