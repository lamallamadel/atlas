package com.example.backend.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.accounting.connector.AccountingUrlPolicy;
import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SF-25, lot 2.2 : relier Odoo (JSON-2 pour Odoo 19, JSON-RPC pour Odoo 17) à un faux Odoo local,
 * refus sans rien enregistrer, correspondances et déconnexion.
 */
@BackendE2ETest
class AccountingConnectionBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-ODOO-A";
    private static final String OTHER = "ORG-ODOO-B";
    private static final String BASE = "/api/v1/integrations/accounting";
    private static final String CONNECTION = BASE + "/connection";
    private static final String MAPPINGS = BASE + "/mappings";

    @Autowired private AccountingUrlPolicy urls;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private OrganizationRepository organizations;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    private FakeOdooServer odoo;

    @BeforeEach
    void startOdoo() throws Exception {
        odoo = new FakeOdooServer();
        urls.setAllowLocal(true);
    }

    @AfterEach
    void stopOdoo() {
        urls.setAllowLocal(false);
        odoo.close();
    }

    private ResultActions call(MockHttpServletRequestBuilder b, String org, String role)
            throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, org)
                        .with(asUser(org, role.toLowerCase() + "-odoo", role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private ResultActions as(String role, MockHttpServletRequestBuilder b) throws Exception {
        return call(b, ORG, role);
    }

    private String connectBody(String url, String database, String login, String key) {
        return "{\"baseUrl\":\""
                + url
                + "\",\"database\":"
                + (database == null ? "null" : "\"" + database + "\"")
                + ",\"login\":"
                + (login == null ? "null" : "\"" + login + "\"")
                + ",\"apiKey\":\""
                + key
                + "\",\"keyExpiresOn\":\""
                + LocalDate.now().plusDays(60)
                + "\"}";
    }

    private ResultActions connect() throws Exception {
        String body = connectBody(odoo.url(), "agence", null, odoo.apiKey);
        return as("ADMIN", post(CONNECTION).content(body));
    }

    private int integrationRows(String org) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM integration_connection WHERE org_id = ?", Integer.class, org);
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    @Test
    void connectsOdoo19ThroughJson2_andNeverGivesTheKeyBack() throws Exception {
        String body =
                connect()
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.status").value("CONNECTEE"))
                        .andExpect(jsonPath("$.provider").value("ODOO"))
                        .andExpect(jsonPath("$.transport").value("ODOO_JSON2"))
                        .andExpect(jsonPath("$.serverVersion").value("19.0"))
                        .andExpect(jsonPath("$.companyName").value("Agence du Port SARL"))
                        .andExpect(jsonPath("$.lockDate").value("2026-06-30"))
                        .andExpect(jsonPath("$.ready").value(false))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(body).doesNotContain(odoo.apiKey);
        assertThat(odoo.calls)
                .contains("/json/2/res.company/search_read db=agence auth=ok")
                .contains("/json/2/account.tax/search_read db=agence auth=ok");

        entityManager.flush();
        String stored =
                jdbc.queryForObject(
                        "SELECT access_token_encrypted FROM integration_connection WHERE org_id = ?"
                                + " AND product = 'ACCOUNTING'",
                        String.class,
                        ORG);
        assertThat(stored).isNotBlank().isNotEqualTo(odoo.apiKey).doesNotContain(odoo.apiKey);

        String read =
                as("MANAGER", get(CONNECTION))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.status").value("CONNECTEE"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(read).doesNotContain(odoo.apiKey);

        as("MANAGER", post(CONNECTION).content(connectBody(odoo.url(), "agence", null, "x")))
                .andExpect(status().isForbidden());
        as("AGENT", get(CONNECTION)).andExpect(status().isForbidden());
        as("ACCOUNTANT", get(CONNECTION)).andExpect(status().isForbidden());

        entityManager.flush();
        entityManager.clear();
        call(get(CONNECTION), OTHER, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECONNECTEE"))
                .andExpect(jsonPath("$.baseUrl").value(nullValue()));
    }

    @Test
    void odoo17GoesThroughJsonRpc_andNeedsTheLogin() throws Exception {
        odoo.version = "17.0";
        as("ADMIN", post(CONNECTION).content(connectBody(odoo.url(), "agence", null, odoo.apiKey)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNTING_LOGIN_REQUIRED")));
        as(
                        "ADMIN",
                        post(CONNECTION)
                                .content(
                                        connectBody(
                                                odoo.url(), "agence", "atlas-tech", "mauvaise")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNTING_KEY_REFUSED")));
        assertThat(integrationRows(ORG)).isZero();

        as(
                        "ADMIN",
                        post(CONNECTION)
                                .content(
                                        connectBody(
                                                odoo.url(), "agence", "atlas-tech", odoo.apiKey)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transport").value("ODOO_JSONRPC"))
                .andExpect(jsonPath("$.serverVersion").value("17.0"))
                .andExpect(jsonPath("$.login").value("atlas-tech"));
        as("ADMIN", get(MAPPINGS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.setup.taxes.length()").value(3));
    }

    @Test
    void aRefusalOrAnOutageSavesNothing() throws Exception {
        as("ADMIN", post(CONNECTION).content(connectBody(odoo.url(), "agence", null, "fausse")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNTING_KEY_REFUSED")))
                .andExpect(jsonPath("$.detail", not(containsString("Traceback"))));

        odoo.version = "16.0";
        as("ADMIN", post(CONNECTION).content(connectBody(odoo.url(), "agence", "u", odoo.apiKey)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNTING_VERSION_UNSUPPORTED")));

        odoo.version = "19.0";
        odoo.failWith = 503;
        connect()
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNTING_UNAVAILABLE")));
        odoo.failWith = 0;

        as(
                        "ADMIN",
                        post(CONNECTION)
                                .content(
                                        "{\"baseUrl\":\""
                                                + odoo.url()
                                                + "\",\"apiKey\":\"k\",\"keyExpiresOn\":\""
                                                + LocalDate.now().minusDays(1)
                                                + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNTING_KEY_EXPIRED")));

        urls.setAllowLocal(false);
        connect()
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNTING_URL_REFUSED")));

        assertThat(integrationRows(ORG)).isZero();
        as("ADMIN", get(CONNECTION)).andExpect(jsonPath("$.status").value("DECONNECTEE"));
    }

    @Test
    void mappingsComeFromTheSoftware_andUnlockValidation() throws Exception {
        connect().andExpect(status().isOk());
        JsonNode m = json(as("ADMIN", get(MAPPINGS)).andExpect(status().isOk()));
        JsonNode tax20 = m.get("taxes").get(4);
        assertThat(tax20.get("key").asText()).isEqualTo("20");
        assertThat(tax20.get("proposedRemoteId").asLong()).isEqualTo(11);
        assertThat(tax20.get("cgncHint").asText()).isEqualTo("4455");
        assertThat(m.get("journals").get(0).get("key").asText()).isEqualTo("SALES");
        assertThat(m.get("journals").get(0).get("proposedRemoteId").asLong()).isEqualTo(21);
        assertThat(m.get("missing")).hasSize(3);

        as(
                        "ADMIN",
                        put(MAPPINGS)
                                .content(
                                        "{\"taxes\":[{\"tvaRate\":20,\"remoteId\":12}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("MAPPING_TAX_MISMATCH")));
        as(
                        "ADMIN",
                        put(MAPPINGS)
                                .content(
                                        "{\"journals\":[{\"usage\":\"SALES\",\"remoteId\":22}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("MAPPING_JOURNAL_MISMATCH")));
        as("ADMIN", put(MAPPINGS).content("{\"fees\":[{\"feeKind\":\"OTHER\",\"remoteId\":99}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("MAPPING_UNKNOWN_PRODUCT")));
        as(
                        "ADMIN",
                        put(MAPPINGS)
                                .content(
                                        "{\"taxes\":[{\"tvaRate\":20,\"remoteId\":11,"
                                                + "\"cgncAccount\":\"44\"}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("CGNC_ACCOUNT_INVALID")));
        as("MANAGER", put(MAPPINGS).content("{}")).andExpect(status().isForbidden());

        as(
                        "ADMIN",
                        put(MAPPINGS)
                                .content(
                                        "{\"taxes\":[{\"tvaRate\":20,\"remoteId\":11,"
                                                + "\"cgncAccount\":\"4455\"}],"
                                                + "\"journals\":[{\"usage\":\"SALES\","
                                                + "\"remoteId\":21},{\"usage\":\"CHECK\","
                                                + "\"remoteId\":22}],"
                                                + "\"fees\":[{\"feeKind\":\"SALE_COMMISSION\","
                                                + "\"remoteId\":31,\"cgncAccount\":\"7124\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.missing.length()").value(0))
                .andExpect(jsonPath("$.taxes[4].remoteLabel").value("TVA 20 %"))
                .andExpect(jsonPath("$.taxes[4].cgncAccount").value("4455"))
                .andExpect(jsonPath("$.journals[3].remoteId").value(22));
        as("ADMIN", get(CONNECTION)).andExpect(jsonPath("$.ready").value(true));
    }

    @Test
    void refreshingRereadsTheSoftware_andARefusedKeyAsksToReconnect() throws Exception {
        connect().andExpect(status().isOk());
        odoo.lockDate = "2026-09-30";
        as("ADMIN", post(CONNECTION + "/refresh-setup"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lockDate").value("2026-09-30"));

        odoo.apiKey = "cle-revoquee-dans-odoo";
        as("ADMIN", post(CONNECTION + "/refresh-setup"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNTING_KEY_REFUSED")));
        as("ADMIN", get(CONNECTION)).andExpect(jsonPath("$.status").value("A_RECONNECTER"));
    }

    @Test
    void disconnectingWipesTheKey_keepsTheMappings_andAnotherSoftwareStartsAfresh()
            throws Exception {
        connect().andExpect(status().isOk());
        as(
                        "ADMIN",
                        put(MAPPINGS)
                                .content(
                                        "{\"journals\":[{\"usage\":\"SALES\",\"remoteId\":21}]}"))
                .andExpect(status().isOk());

        as("ADMIN", post(CONNECTION).content(connectBody(odoo.url(), "autre", null, odoo.apiKey)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("ACCOUNTING_ALREADY_CONNECTED")));

        as("ADMIN", delete(CONNECTION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECONNECTEE"));
        entityManager.flush();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM integration_connection WHERE org_id = ? AND"
                                        + " access_token_encrypted IS NOT NULL",
                                Integer.class,
                                ORG))
                .isZero();
        as("ADMIN", get(MAPPINGS)).andExpect(jsonPath("$.journals[0].remoteId").value(21));
        as("ADMIN", post(CONNECTION + "/refresh-setup")).andExpect(status().isConflict());

        // Même logiciel : la connexion revient avec ses correspondances.
        connect().andExpect(status().isOk());
        as("ADMIN", get(MAPPINGS)).andExpect(jsonPath("$.journals[0].remoteId").value(21));

        // Autre base : les correspondances visaient l'ancienne, elles repartent de zéro.
        as("ADMIN", delete(CONNECTION)).andExpect(status().isOk());
        odoo.database = "autre";
        as("ADMIN", post(CONNECTION).content(connectBody(odoo.url(), "autre", null, odoo.apiKey)))
                .andExpect(status().isOk());
        as("ADMIN", get(MAPPINGS)).andExpect(jsonPath("$.journals[0].remoteId").value(nullValue()));
    }

    @Test
    void warnsWhenTheOdooCompanyIsNotTheAgency() throws Exception {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(ORG);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Agence du Port");
        o.setVerificationIce("009999999000011");
        organizations.save(o);

        connect()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[0]", containsString("ne porte pas l'ICE")));

        as("ADMIN", delete(CONNECTION)).andExpect(status().isOk());
        odoo.companyVat = "MA 009999999000011";
        connect().andExpect(status().isOk()).andExpect(jsonPath("$.warnings.length()").value(0));
    }
}
