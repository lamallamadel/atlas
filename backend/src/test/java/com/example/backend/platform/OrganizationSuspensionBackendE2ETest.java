package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.ApiKeyEntity;
import com.example.backend.entity.CustomDomainMappingEntity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.portal.assistant.PortalAssistantSettings;
import com.example.backend.repository.CustomDomainMappingRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.service.ApiKeyService;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** SF-26, EX-PLT-005 et EX-PLT-006 : suspendre ferme l'accès tout de suite, réactiver le rouvre. */
@BackendE2ETest
class OrganizationSuspensionBackendE2ETest extends BaseBackendE2ETest {

    private static final String BASE = "/api/v1/admin/organizations";
    private static final String PLATFORM = "sus-plateforme";
    private static final String ORG = "sus-agence";
    private static final String OTHER = "sus-autre";
    private static final String OWNER = "sus-proprietaire";

    @Autowired private OrganizationRepository organizations;
    @Autowired private PlatformJournal journal;
    @Autowired private ApiKeyService apiKeys;
    @Autowired private AgencyStates agencies;
    @Autowired private CustomDomainMappingRepository domains;
    @Autowired private BackendE2ETestDataBuilder testData;
    @Autowired private PortalAssistantSettings assistant;

    @BeforeEach
    void setUp() {
        organization(PLATFORM, OrganizationEntity.TYPE_AGENCY, "Équipe");
        organization(ORG, OrganizationEntity.TYPE_AGENCY, "Agence du Rif");
        organization(OTHER, OrganizationEntity.TYPE_AGENCY, "Agence voisine");
        organization(OWNER, OrganizationEntity.TYPE_OWNER, "Propriétaire");
        organization("sus-atlas", OrganizationEntity.TYPE_PLATFORM, "Atlas");
    }

    private void organization(String orgId, String type, String name) {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(orgId);
        o.setOrgType(type);
        o.setDisplayName(name);
        organizations.saveAndFlush(o);
    }

    private ResultActions read(String path, String orgId, String role) throws Exception {
        return mockMvc.perform(
                get(path)
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, "u-" + role.toLowerCase(), role)));
    }

    private ResultActions decide(String orgId, String verb, String reason) throws Exception {
        return mockMvc.perform(
                post(BASE + "/" + orgId + "/" + verb)
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "super-1", "SUPER_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", reason))));
    }

    @Test
    void suspendedMembersAreRefusedAtOnce() throws Exception {
        read("/api/v1/dossiers", ORG, "ADMIN").andExpect(status().isOk());

        decide(ORG, "suspend", "Fraude présumée")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orgId").value(ORG))
                .andExpect(jsonPath("$.suspendedAt").exists());

        for (String role : List.of("ADMIN", "MANAGER", "AGENT")) {
            read("/api/v1/dossiers", ORG, role)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ORG_SUSPENDED"))
                    .andExpect(content().string(not(containsString("Fraude"))));
        }
        read("/api/v1/me", ORG, "ADMIN").andExpect(status().isOk());
    }

    @Test
    void suspendedOwnerIsRefused() throws Exception {
        read("/api/v1/owner/mandate-requests", OWNER, "OWNER").andExpect(status().isOk());

        decide(OWNER, "suspend", "Annonces fictives").andExpect(status().isOk());

        read("/api/v1/owner/mandate-requests", OWNER, "OWNER")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORG_SUSPENDED"));
    }

    @Test
    void suspendedApiKeyIsRefused() throws Exception {
        String key =
                apiKeys.createApiKey(
                                ORG, "test", null, ApiKeyEntity.ApiTier.values()[0], null, null)
                        .getPlainTextKey();
        mockMvc.perform(get("/api/public/v1/dossiers").header("X-API-Key", key))
                .andExpect(status().isOk());

        decide(ORG, "suspend", "Impayés").andExpect(status().isOk());

        mockMvc.perform(get("/api/public/v1/dossiers").header("X-API-Key", key))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORG_SUSPENDED"));
    }

    @Test
    void reactivationRestoresAccess() throws Exception {
        decide(ORG, "suspend", "Vérification en cours").andExpect(status().isOk());

        decide(ORG, "reactivate", "Documents reçus")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suspendedAt").doesNotExist());

        read("/api/v1/dossiers", ORG, "ADMIN").andExpect(status().isOk());
    }

    @Test
    void reasonIsRequired() throws Exception {
        for (String reason : List.of("", "   ", " ab ", "x".repeat(501))) {
            decide(ORG, "suspend", reason)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail", containsString("REASON_REQUIRED")));
        }
        read("/api/v1/dossiers", ORG, "ADMIN").andExpect(status().isOk());
    }

    @Test
    void conflictsAndProtections() throws Exception {
        decide(ORG, "reactivate", "Pour rien")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("NOT_SUSPENDED")));
        decide(ORG, "suspend", "Première fois").andExpect(status().isOk());
        decide(ORG, "suspend", "Deuxième fois")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("ALREADY_SUSPENDED")));
        for (String protectedOrg : List.of("sus-atlas", PLATFORM)) {
            decide(protectedOrg, "suspend", "Erreur de ligne")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail", containsString("ORG_PROTECTED")));
        }
        decide("inconnue", "suspend", "Faute de frappe")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail", containsString("ORG_NOT_FOUND")));
    }

    @Test
    void otherAgenciesAndThePlatformAreUntouched() throws Exception {
        decide(ORG, "suspend", "Fraude présumée").andExpect(status().isOk());

        read("/api/v1/dossiers", OTHER, "ADMIN").andExpect(status().isOk());
        mockMvc.perform(
                        get("/api/v1/dossiers")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(PLATFORM, "super-1", "SUPER_ADMIN", "ADMIN")))
                // Lot 2 : il lui faut un accès support ; la suspension, elle, ne le bloque pas.
                .andExpect(jsonPath("$.code").value("SUPPORT_ACCESS_REQUIRED"));
    }

    @Test
    void listSearchesAndFiltersSuspended() throws Exception {
        decide(ORG, "suspend", "Fraude présumée").andExpect(status().isOk());

        read(BASE + "?q=sus-&suspended=true", PLATFORM, "SUPER_ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].orgId").value(ORG))
                .andExpect(jsonPath("$.content[0].name").value("Agence du Rif"));
        read(BASE + "?q=VOISINE", PLATFORM, "SUPER_ADMIN")
                .andExpect(jsonPath("$.content[0].orgId").value(OTHER));
        read(BASE + "?q=sus-&type=OWNER", PLATFORM, "SUPER_ADMIN")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].orgId").value(OWNER));
        // « % » et « _ » se cherchent comme du texte, pas comme des jokers.
        read(BASE + "?q=%25", PLATFORM, "SUPER_ADMIN")
                .andExpect(jsonPath("$.totalElements").value(0));
        read(BASE, ORG, "ADMIN").andExpect(status().isForbidden());
        read(BASE, PLATFORM, "MODERATOR").andExpect(status().isForbidden());
    }

    @Test
    void journalKeepsBothDecisions() throws Exception {
        decide(ORG, "suspend", " Fraude présumée ").andExpect(status().isOk());
        decide(ORG, "reactivate", "Erreur levée").andExpect(status().isOk());

        assertThat(journal.search(ORG, null, PageRequest.of(0, 10)).getContent())
                .extracting(PlatformJournalEntry::getAction, PlatformJournalEntry::getReason)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("ORG_REACTIVATED", "Erreur levée"),
                        org.assertj.core.groups.Tuple.tuple("ORG_SUSPENDED", "Fraude présumée"));
    }

    /**
     * SF-33, CA-AGT-059 (partie {@code config}) : une agence suspendue n'a plus d'assistant sur son
     * domaine, ne reçoit plus de visiteur depuis le portail commun, et retrouve les deux une fois
     * réactivée, sans rien régler de nouveau.
     */
    @Test
    void suspendedAgencyHasNoPortalAssistant() throws Exception {
        String domain = "rif-suspension.atlas-test.invalid";
        agencies.active(ORG);
        CustomDomainMappingEntity m = new CustomDomainMappingEntity();
        m.setOrgId(ORG);
        m.setDomain(domain);
        m.setDnsConfigured(true);
        m.setStatus("active");
        domains.save(m);
        Annonce listing =
                testData.annonceBuilder()
                        .withOrgId(ORG)
                        .withTitle("Appartement Malabata")
                        .withType(AnnonceType.SALE)
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .withCity("Tanger")
                        .withPrice(new BigDecimal("1200000"))
                        .withCurrency("MAD")
                        .persist();
        assistant.setEnabled(true);
        try {
            mockMvc.perform(
                            put("/api/v1/agents/portal")
                                    .header(TENANT_HEADER, ORG)
                                    .with(asUser(ORG, "u-admin", "ADMIN"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"enabled\":true}"))
                    .andExpect(status().isOk());
            assistantConfig(domain).andExpect(jsonPath("$.enabled").value(true));
            handoffOpen(listing.getId()).andExpect(jsonPath("$.open").value(true));

            decide(ORG, "suspend", "Fraude présumée").andExpect(status().isOk());

            assistantConfig(domain)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.enabled").value(false))
                    .andExpect(content().string(not(containsString("Fraude"))));
            mockMvc.perform(
                            post("/api/v1/portal/assistant/conversations")
                                    .with(
                                            r -> {
                                                r.setServerName(domain);
                                                return r;
                                            }))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail").value(containsString("ASSISTANT_OFF")));
            // Suspendue, ses annonces ne sont plus publiques : il n'y a plus rien à transmettre.
            handoffOpen(listing.getId()).andExpect(status().isNotFound());

            decide(ORG, "reactivate", "Vérification faite").andExpect(status().isOk());
            assistantConfig(domain).andExpect(jsonPath("$.enabled").value(true));
            handoffOpen(listing.getId()).andExpect(jsonPath("$.open").value(true));
        } finally {
            assistant.setEnabled(false);
        }
    }

    private ResultActions assistantConfig(String host) throws Exception {
        return mockMvc.perform(
                get("/api/v1/portal/assistant/config")
                        .with(
                                r -> {
                                    r.setServerName(host);
                                    return r;
                                }));
    }

    private ResultActions handoffOpen(Long annonceId) throws Exception {
        return mockMvc.perform(get("/api/v1/portal/assistant/annonces/" + annonceId + "/handoff"));
    }
}
