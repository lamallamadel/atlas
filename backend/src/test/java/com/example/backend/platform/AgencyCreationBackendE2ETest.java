package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** SF-26, EX-PLT-007 et EX-PLT-009 : une agence créée est complète, ou n'existe pas. */
@BackendE2ETest
class AgencyCreationBackendE2ETest extends BaseBackendE2ETest {

    private static final String AGENCIES = "/api/v1/admin/agencies";
    private static final String PLATFORM = "cre-plateforme";

    @Autowired private OrganizationRepository organizations;
    @Autowired private PlatformJournal journal;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AgencyCreationService creation;
    @Autowired private PlatformTransactionManager transactions;

    @MockitoBean private AgencyAdminDirectory directory;

    @BeforeEach
    void directoryWorks() {
        when(directory.create(any())).thenReturn("kc-admin");
        when(directory.sendInvitation(anyString(), anyString())).thenReturn(true);
    }

    private static Map<String, Object> request(String name) {
        Map<String, Object> r = new HashMap<>();
        r.put("name", name);
        r.put("city", "Tanger");
        r.put("phone", "0661000111");
        r.put("adminFirstName", "Samira");
        r.put("adminLastName", "Bennis");
        r.put("adminEmail", " Samira@Detroit.ma ");
        return r;
    }

    private ResultActions create(Map<String, Object> body, String role) throws Exception {
        return mockMvc.perform(
                post("/api/v1/admin/agencies")
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "super-1", role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private ResultActions read(String path, String role) throws Exception {
        return mockMvc.perform(
                get(path).header(TENANT_HEADER, PLATFORM).with(asUser(PLATFORM, "super-1", role)));
    }

    private String createdId(Map<String, Object> body) throws Exception {
        return objectMapper
                .readTree(
                        create(body, "SUPER_ADMIN")
                                .andExpect(status().isCreated())
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                .get("orgId")
                .asText();
    }

    private int rows(String table, String orgId) {
        return jdbc.queryForObject(
                "select count(*) from " + table + " where org_id = ?", Integer.class, orgId);
    }

    @Test
    void theAgencyIsComplete() throws Exception {
        String orgId = createdId(request("Agence du Détroit"));

        assertThat(orgId).matches("AG-AGENCE-DU-DETROIT-[A-Z0-9]{4}");
        OrganizationEntity org = organizations.findByOrgId(orgId).orElseThrow();
        assertThat(org.getOrgType()).isEqualTo(OrganizationEntity.TYPE_AGENCY);
        assertThat(org.getDisplayName()).isEqualTo("Agence du Détroit");
        assertThat(org.getCity()).isEqualTo("Tanger");
        assertThat(org.getContactPhone()).isEqualTo("+212661000111");
        assertThat(org.isVerified()).isFalse();
        assertThat(rows("organization_settings", orgId)).isEqualTo(1);
        assertThat(rows("referential", orgId)).isPositive();
        assertThat(
                        jdbc.queryForObject(
                                "select status from agency_subscription where org_id = ?",
                                String.class,
                                orgId))
                .isEqualTo("TRIAL");

        ArgumentCaptor<AgencyAdminDirectory.AdminAccount> account =
                ArgumentCaptor.forClass(AgencyAdminDirectory.AdminAccount.class);
        verify(directory).create(account.capture());
        assertThat(account.getValue())
                .isEqualTo(
                        new AgencyAdminDirectory.AdminAccount(
                                "samira@detroit.ma", "Samira", "Bennis", orgId));
        verify(directory).sendInvitation(orgId, "kc-admin");
        assertThat(journal.search(orgId, "AGENCY_CREATED", PageRequest.of(0, 5))).hasSize(1);
    }

    @Test
    void anArabicNameStillGivesAValidIdentifier() throws Exception {
        assertThat(createdId(request("وكالة البوغاز"))).matches("AG-AGENCE-[A-Z0-9]{4}");
        assertThat(createdId(request("A".repeat(200)))).hasSizeLessThanOrEqualTo(40);
    }

    @Test
    void invalidRequestsAreRefusedBeforeAnyAccount() throws Exception {
        for (Map.Entry<String, Object> bad :
                Map.<String, Object>of(
                                "name", " ",
                                "city", "",
                                "adminFirstName", "",
                                "adminLastName", " ",
                                "adminEmail", "pas-une-adresse",
                                "phone", "12")
                        .entrySet()) {
            Map<String, Object> body = request("Agence refusée");
            body.put(bad.getKey(), bad.getValue());
            create(body, "SUPER_ADMIN").andExpect(status().isBadRequest());
        }
        create(request("Agence refusée"), "MODERATOR").andExpect(status().isForbidden());
        create(request("Agence refusée"), "ADMIN").andExpect(status().isForbidden());
        verify(directory, never()).create(any());
    }

    @Test
    void anInvitationThatDoesNotLeaveKeepsTheAgencyAndCanBeSentAgain() throws Exception {
        when(directory.sendInvitation(anyString(), anyString())).thenReturn(false);
        String body =
                create(request("Agence sans e-mail"), "SUPER_ADMIN")
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.invitationSent").value(false))
                        .andExpect(jsonPath("$.adminUserId").value("kc-admin"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String orgId = objectMapper.readTree(body).get("orgId").asText();

        invite(orgId).andExpect(status().isBadGateway());
        when(directory.sendInvitation(orgId, "kc-admin")).thenReturn(true);
        invite(orgId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invitationSent").value(true));
        assertThat(journal.search(orgId, "INVITATION_SENT", PageRequest.of(0, 5))).hasSize(1);
    }

    private ResultActions invite(String orgId) throws Exception {
        return mockMvc.perform(
                post("/api/v1/admin/agencies/" + orgId + "/members/kc-admin/invitation")
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "super-1", "SUPER_ADMIN")));
    }

    /** Vraies transactions : rien ne doit rester après un échec, d'un côté comme de l'autre. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void nothingRemainsWhenTheDirectoryRefuses() throws Exception {
        when(directory.create(any()))
                .thenThrow(
                        new ResponseStatusException(
                                HttpStatus.CONFLICT, "ACCOUNT_EXISTS: un compte existe déjà."));

        create(request("Agence en double"), "SUPER_ADMIN")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNT_EXISTS")));

        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from organization where display_name = ?",
                                Integer.class,
                                "Agence en double"))
                .isZero();
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from referential where org_id like ?",
                                Integer.class,
                                "AG-AGENCE-EN-DOUBLE-%"))
                .isZero();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void theAccountIsRemovedWhenTheDatabaseRollsBack() {
        // Identifiant propre : les autres tests, annulés par Spring, retirent aussi « kc-admin ».
        when(directory.create(any())).thenReturn("kc-annule");
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        tx -> {
                            creation.create(
                                    new AgencyCreationService.CreateRequest(
                                            "Agence annulée",
                                            "Tanger",
                                            null,
                                            null,
                                            "Samira",
                                            "Bennis",
                                            "samira@annulee.ma",
                                            null,
                                            null));
                            tx.setRollbackOnly();
                        });

        verify(directory).remove("kc-annule");
    }

    @Test
    void theSheetGathersWhatThePlatformKnows() throws Exception {
        String orgId = createdId(request("Agence du Rif"));

        read(AGENCIES + "/" + orgId, "SUPER_ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organization.name").value("Agence du Rif"))
                .andExpect(jsonPath("$.contact.phone").value("+212661000111"))
                .andExpect(jsonPath("$.verification.status").value("NONE"))
                .andExpect(jsonPath("$.subscription.state").value("TRIAL"))
                .andExpect(jsonPath("$.usage.dossiers").value(0))
                .andExpect(jsonPath("$.messages.usedUnits").value(0))
                .andExpect(jsonPath("$.modules[*].key", hasItem("module.neuf")))
                .andExpect(jsonPath("$.members").isArray());
    }

    @Test
    void theSheetIsForAgenciesAndForTheSuperAdminOnly() throws Exception {
        OrganizationEntity owner = new OrganizationEntity();
        owner.setOrgId("cre-proprietaire");
        owner.setOrgType(OrganizationEntity.TYPE_OWNER);
        owner.setDisplayName("Nadia I.");
        organizations.saveAndFlush(owner);
        for (String orgId : List.of("cre-proprietaire", "inconnue")) {
            read(AGENCIES + "/" + orgId, "SUPER_ADMIN").andExpect(status().isNotFound());
        }
        String orgId = createdId(request("Agence fermée"));
        read(AGENCIES + "/" + orgId, "MODERATOR").andExpect(status().isForbidden());
        read(AGENCIES + "/" + orgId, "ADMIN").andExpect(status().isForbidden());
    }
}
