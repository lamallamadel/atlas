package com.example.backend.branding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.CustomDomainMappingRepository;
import com.example.backend.repository.OrganizationRepository;
import com.sun.net.httpserver.HttpServer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SF-13, EX-MB-005, de bout en bout : l'administrateur ajoute son domaine, le vérifie, Atlas le
 * déclare chez Cloudflare (faux serveur local), le voit s'ouvrir en https (essai remplacé, aucun
 * vrai réseau) et le domaine passe « actif » ; le portail l'ouvre et le serveur web peut y émettre
 * un certificat. L'application de test garde les certificats éteints ({@code none}) : le service
 * est construit ici avec le fournisseur Cloudflare, sur la vraie base.
 */
@BackendE2ETest
class CustomDomainCertificateBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-CERT-A";
    private static final String DOMAIN = "immo-cert.atlas-test.invalid";
    private static final String BASE = "/api/v1/custom-domains";

    @Autowired private CustomDomainMappingRepository domains;
    @Autowired private OrganizationRepository organizations;
    @PersistenceContext private EntityManager entityManager;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, role.toLowerCase() + "-" + org, role));
    }

    @Test
    void theScreenKnowsWhetherTheDomainIsOpenOnAtlas() throws Exception {
        mockMvc.perform(as(get(BASE + "/availability"), A, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.cnameTarget").value("domaines.atlas-test.invalid"))
                .andExpect(jsonPath("$.certificates").value(false));
        for (String role : List.of("MANAGER", "AGENT", "OWNER")) {
            mockMvc.perform(as(get(BASE + "/availability"), A, role))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void aVerifiedDomainOpensInHttpsOnceItsCertificateIsSeen() throws Exception {
        OrganizationEntity agency = new OrganizationEntity();
        agency.setOrgId(A);
        agency.setOrgType(OrganizationEntity.TYPE_AGENCY);
        agency.setDisplayName("Immo Cert");
        organizations.save(agency);

        List<String> cloudflareCalls = new CopyOnWriteArrayList<>();
        HttpServer fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext(
                "/zones/zone-e2e/custom_hostnames",
                ex -> {
                    cloudflareCalls.add(ex.getRequestMethod() + " " + ex.getRequestURI());
                    byte[] body =
                            ("GET".equals(ex.getRequestMethod())
                                            ? "{\"result\":[]}"
                                            : "{\"result\":{\"id\":\"ch-e2e\"}}")
                                    .getBytes(StandardCharsets.UTF_8);
                    ex.sendResponseHeaders(200, body.length);
                    ex.getResponseBody().write(body);
                    ex.close();
                });
        fake.start();
        try {
            CloudflareCustomHostnames cloudflare =
                    new CloudflareCustomHostnames("http://unused", "zone-e2e", "jeton");
            cloudflare.setBaseUrl("http://127.0.0.1:" + fake.getAddress().getPort());
            LocalDateTime until = LocalDateTime.now().plusDays(90).withNano(0);
            CertificateProbe probe =
                    new CertificateProbe() {
                        @Override
                        public Optional<LocalDateTime> validUntil(String domain) {
                            return DOMAIN.equals(domain) ? Optional.of(until) : Optional.empty();
                        }
                    };
            DomainCertificates certificates =
                    new DomainCertificates(domains, cloudflare, probe, "cloudflare");

            mockMvc.perform(
                            as(post(BASE), A, "ADMIN")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            objectMapper.writeValueAsString(
                                                    Map.of("domain", DOMAIN, "isPrimary", true))))
                    .andExpect(status().isOk());
            entityManager.flush();
            entityManager.clear();

            // L'agence a publié son TXT (la vérification réelle lit le DNS, testée à part).
            var mapping = domains.findByDomain(DOMAIN).orElseThrow();
            mapping.setDnsConfigured(true);
            mapping.setStatus("ssl_pending");
            certificates.domainVerified(mapping);
            domains.save(mapping);
            assertThat(cloudflareCalls)
                    .containsExactly(
                            "GET /zones/zone-e2e/custom_hostnames?hostname=" + DOMAIN,
                            "POST /zones/zone-e2e/custom_hostnames");

            mockMvc.perform(as(get(BASE), A, "ADMIN"))
                    .andExpect(jsonPath("$[0].status").value("ssl_pending"))
                    .andExpect(jsonPath("$[0].sslEnabled").value(false));

            certificates.checkAll();
            entityManager.flush();
            entityManager.clear();

            mockMvc.perform(as(get(BASE), A, "ADMIN"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].domain").value(DOMAIN))
                    .andExpect(jsonPath("$[0].status").value("active"))
                    .andExpect(jsonPath("$[0].sslEnabled").value(true))
                    .andExpect(jsonPath("$[0].sslProvider").value("cloudflare"))
                    .andExpect(jsonPath("$[0].sslCertificateArn").doesNotExist());
            var saved = domains.findByDomain(DOMAIN).orElseThrow();
            assertThat(saved.getSslExpiresAt()).isEqualTo(until);
            assertThat(saved.getSslCertificateArn()).isEqualTo("ch-e2e");
            assertThat(cloudflareCalls).hasSize(2);

            mockMvc.perform(get("/api/v1/portal/domaines/" + DOMAIN))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.domain").value(DOMAIN));
            mockMvc.perform(get("/api/v1/portal/domaines/tls").param("domain", DOMAIN))
                    .andExpect(status().isOk());

            // Retrait : Atlas retire aussi la déclaration chez Cloudflare.
            certificates.domainRemoved(saved);
            assertThat(cloudflareCalls)
                    .last()
                    .isEqualTo("DELETE /zones/zone-e2e/custom_hostnames/ch-e2e");
        } finally {
            fake.stop(0);
        }
    }
}
