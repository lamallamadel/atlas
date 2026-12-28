package com.example.backend.developer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.CustomDomainMappingRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.support.AgencyStates;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : domaines personnalisés d'une agence ({@code /api/v1/custom-domains}). Administrateur de
 * l'agence. {@code custom_domain_mapping} n'a pas de filtre d'agence : chaque route par nom de
 * domaine vérifie l'agence. La vérification lit le vrai enregistrement TXT et ne déclare jamais le
 * certificat émis. Pas de module.
 */
@BackendE2ETest
class CustomDomainActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-DOMAIN-A";
    private static final String B = "ORG-DOMAIN-B";
    private static final String BASE = "/api/v1/custom-domains";
    // .invalid ne se résout jamais (RFC 2606) : la vérification échoue sans dépendre du réseau.
    private static final String DOMAIN = "immo-a.atlas-test.invalid";

    @Autowired private AgencyStates agencies;
    @Autowired private CustomDomainMappingRepository domains;
    @Autowired private OrganizationRepository organizations;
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

    private void add(String org, String domain) throws Exception {
        send(as(post(BASE), org, "ADMIN"), Map.of("domain", domain, "isPrimary", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("pending_verification"));
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void theAdminAddsAVerifiesAndRemovesItsDomain() throws Exception {
        add(A, "  Immo-A.Atlas-Test.INVALID. ");
        mockMvc.perform(as(get(BASE + "/" + DOMAIN), A, "ADMIN"))
                .andExpect(jsonPath("$.domain").value(DOMAIN))
                .andExpect(jsonPath("$.txtVerificationCode").exists());

        mockMvc.perform(as(post(BASE + "/" + DOMAIN + "/verify"), A, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(false));
        entityManager.flush();
        entityManager.clear();
        var mapping = domains.findByDomain(DOMAIN).orElseThrow();
        assertThat(mapping.getStatus()).isEqualTo("dns_pending");
        assertThat(mapping.getSslEnabled()).isNotEqualTo(Boolean.TRUE);
        assertThat(mapping.getSslCertificateArn()).isNull();

        mockMvc.perform(as(delete(BASE + "/" + DOMAIN), A, "ADMIN"))
                .andExpect(status().isNoContent());
        entityManager.flush();
        assertThat(domains.findByDomain(DOMAIN)).isEmpty();
    }

    @Test
    void theDomainShowsTheAgencyPageOnlyOnceItsDnsIsVerified() throws Exception {
        OrganizationEntity agency = new OrganizationEntity();
        agency.setOrgId(A);
        agency.setOrgType(OrganizationEntity.TYPE_AGENCY);
        agency.setDisplayName("Immo A");
        organizations.save(agency);
        add(A, DOMAIN);
        mockMvc.perform(as(get(BASE + "/" + DOMAIN), A, "ADMIN"))
                .andExpect(jsonPath("$.cnameTarget").value("domaines.atlas-test.invalid"));

        // Avant la vérification : ni page, ni certificat.
        mockMvc.perform(get("/api/v1/portal/domaines/" + DOMAIN)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/portal/domaines/tls").param("domain", DOMAIN))
                .andExpect(status().isNotFound());

        var mapping = domains.findByDomain(DOMAIN).orElseThrow();
        mapping.setDnsConfigured(true);
        mapping.setStatus("ssl_pending");
        domains.save(mapping);
        entityManager.flush();
        entityManager.clear();

        String key = organizations.findByOrgId(A).orElseThrow().getPublicKey();
        mockMvc.perform(get("/api/v1/portal/domaines/Immo-A.atlas-test.invalid"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.domain").value(DOMAIN))
                .andExpect(jsonPath("$.path").value(org.hamcrest.Matchers.endsWith("-" + key)));
        mockMvc.perform(get("/api/v1/portal/domaines/tls").param("domain", DOMAIN))
                .andExpect(status().isOk());
        mockMvc.perform(
                        get("/api/v1/portal/domaines/tls")
                                .param("domain", "autre.atlas-test.invalid"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/portal/domaines/tls")).andExpect(status().isNotFound());
    }

    @Test
    void anotherAgencyNeitherSeesVerifiesNorRemovesTheDomain() throws Exception {
        add(A, DOMAIN);

        mockMvc.perform(as(get(BASE + "/" + DOMAIN), B, "ADMIN")).andExpect(status().isNotFound());
        mockMvc.perform(as(post(BASE + "/" + DOMAIN + "/verify"), B, "ADMIN"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(delete(BASE + "/" + DOMAIN), B, "ADMIN"))
                .andExpect(status().isNotFound());
        send(as(post(BASE), B, "ADMIN"), Map.of("domain", DOMAIN)).andExpect(status().isConflict());

        entityManager.flush();
        entityManager.clear();
        var mapping = domains.findByDomain(DOMAIN).orElseThrow();
        assertThat(mapping.getOrgId()).isEqualTo(A);
        assertThat(mapping.getVerificationAttempts()).isZero();
    }

    @Test
    void invalidDomainsAreRefused() throws Exception {
        for (Object domain :
                List.of("pas un domaine", "localhost", "-a.ma", "a..ma", "http://a.ma", 42)) {
            send(as(post(BASE), A, "ADMIN"), Map.of("domain", domain))
                    .andExpect(status().isBadRequest());
        }
        send(as(post(BASE), A, "ADMIN"), Map.of("domain", DOMAIN, "isPrimary", "oui"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(post(BASE + "/inconnu.atlas-test.invalid/verify"), A, "ADMIN"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(delete(BASE + "/inconnu.atlas-test.invalid"), A, "ADMIN"))
                .andExpect(status().isNotFound());
    }

    @Test
    void membersAndReadOnlyAgenciesChangeNothing() throws Exception {
        add(A, DOMAIN);
        for (String role : List.of("AGENT", "MANAGER")) {
            send(as(post(BASE), A, role), Map.of("domain", "autre.atlas-test.invalid"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(as(post(BASE + "/" + DOMAIN + "/verify"), A, role))
                    .andExpect(status().isForbidden());
            mockMvc.perform(as(delete(BASE + "/" + DOMAIN), A, role))
                    .andExpect(status().isForbidden());
        }
        agencies.readOnly(A);
        mockMvc.perform(as(delete(BASE + "/" + DOMAIN), A, "ADMIN"))
                .andExpect(status().isPaymentRequired());
        entityManager.flush();
        assertThat(domains.findByDomain(DOMAIN)).isPresent();
    }
}
