package com.example.backend.account;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** Paramètres → Profil : compte de l'utilisateur connecté et nom de son agence. */
@BackendE2ETest
class AccountBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "compte-agence";

    @Autowired private OrganizationRepository organizations;

    @AfterEach
    void cleanUp() {
        organizations.findByOrgId(ORG).ifPresent(organizations::delete);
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
