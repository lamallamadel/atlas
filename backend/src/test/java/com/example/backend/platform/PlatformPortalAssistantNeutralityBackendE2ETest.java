package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.CustomDomainMappingEntity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.portal.assistant.PortalAssistantSettings;
import com.example.backend.repository.CustomDomainMappingRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-33, lot 6, seconde demande (EX-AGT-111, EX-AGT-112, CA-AGT-054 ; D-AGT-17) : l'équipe Atlas
 * lit la neutralité de l'assistant du portail commun entre annonceurs, et les volumes par agence.
 * Seuil : 20 points d'écart sur 30 jours, signalé dans « À traiter ». Rien ne s'écrit par ces
 * routes, et aucune agence ne lit la mesure.
 *
 * <p>La seconde moitié de CA-AGT-055 (accès support : l'écran Agents IA se lit, toute écriture
 * répond 403) est dans {@code AgentsBackendE2ETest}.
 */
@BackendE2ETest
class PlatformPortalAssistantNeutralityBackendE2ETest extends BaseBackendE2ETest {

    private static final String PLATFORM = "neu-plateforme";
    private static final String A = "ORG-NEU-A";
    private static final String B = "ORG-NEU-B";
    private static final String C = "ORG-NEU-C";
    private static final String OWNER = "ORG-NEU-PARTICULIER";
    private static final String DOMAIN_A = "immo-neu.atlas-test.invalid";
    private static final String COMMON = "localhost";
    private static final String CITY = "Neutraville";
    private static final String NEUTRALITY = "/api/v1/admin/portal-assistant/neutrality";
    private static final String VOLUMES = "/api/v1/admin/portal-assistant/volumes";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Africa/Casablanca"));

    @Autowired private PortalAssistantSettings server;
    @Autowired private OrganizationRepository organizations;
    @Autowired private CustomDomainMappingRepository domains;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    @BeforeEach
    void serverOn() {
        server.setEnabled(true);
    }

    @AfterEach
    void serverOff() {
        server.setEnabled(false);
    }

    private void agency(String orgId, String name, boolean assistantOn) throws Exception {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(orgId);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName(name);
        organizations.save(o);
        if (assistantOn) {
            mockMvc.perform(
                            put("/api/v1/agents/portal")
                                    .header(TENANT_HEADER, orgId)
                                    .with(asUser(orgId, "admin-neu", "ADMIN"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"enabled\":true}"))
                    .andExpect(status().isOk());
        }
    }

    private Annonce annonce(String orgId, String title) {
        return data.annonceBuilder()
                .withOrgId(orgId)
                .withTitle(title)
                .withType(AnnonceType.SALE)
                .withStatus(AnnonceStatus.PUBLISHED)
                .withCity(CITY)
                .withPrice(new BigDecimal("900000"))
                .withCurrency("MAD")
                .persist();
    }

    private ResultActions search(String host) throws Exception {
        return mockMvc.perform(
                get("/api/v1/portal/assistant/annonces")
                        .param("city", CITY)
                        .with(
                                r -> {
                                    r.setServerName(host);
                                    return r;
                                }));
    }

    private ResultActions handoff(Long annonceId, String phone, String host) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("annonceId", annonceId);
        body.put("name", "Visiteur " + phone);
        body.put("phone", phone);
        body.put("consent", true);
        body.put("consentVersion", "ASSISTANT_CONTACT_V1");
        body.put("language", "fr");
        return mockMvc.perform(
                post("/api/v1/portal/assistant/handoff")
                        .with(
                                r -> {
                                    r.setServerName(host);
                                    return r;
                                })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private ResultActions read(String path, String role) throws Exception {
        entityManager.flush();
        entityManager.clear();
        return mockMvc.perform(
                get(path).header(TENANT_HEADER, PLATFORM).with(asUser(PLATFORM, "super-1", role)));
    }

    private JsonNode json(String path) throws Exception {
        return objectMapper.readTree(
                read(path, "SUPER_ADMIN")
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    /** Ligne d'un annonceur dans la mesure : par son organisation, ou les particuliers. */
    private static JsonNode row(JsonNode measure, String advertiser) {
        for (JsonNode r : measure.get("rows")) {
            if (advertiser == null
                    ? r.get("owners").asBoolean()
                    : advertiser.equals(r.get("advertiser").asText(null))) {
                return r;
            }
        }
        throw new AssertionError("annonceur absent de la mesure : " + advertiser);
    }

    private static JsonNode agencyRow(JsonNode volumes, String orgId) {
        for (JsonNode a : volumes.get("agencies")) {
            if (orgId.equals(a.get("orgId").asText())) {
                return a;
            }
        }
        throw new AssertionError("agence absente des volumes : " + orgId);
    }

    /** Compteurs du jour d'un annonceur tels qu'ils sont en base : cités, transmis, refusés. */
    private List<Integer> counted(String advertiser) {
        return jdbc
                .query(
                        "select cited, handoffs, refused from portal_assistant_advertiser_day"
                                + " where advertiser = ?",
                        (row, i) -> List.of(row.getInt(1), row.getInt(2), row.getInt(3)),
                        advertiser)
                .stream()
                .flatMap(List::stream)
                .toList();
    }

    private void day(String advertiser, int daysAgo, int cited, int handoffs) {
        jdbc.update(
                "insert into portal_assistant_advertiser_day (advertiser, on_day, cited, handoffs)"
                        + " values (?, ?, ?, ?)",
                advertiser,
                TODAY.minusDays(daysAgo),
                cited,
                handoffs);
    }

    private List<String> gaps(String role) throws Exception {
        JsonNode todo =
                objectMapper.readTree(
                        read("/api/v1/admin/todo", role)
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        List<String> out = new ArrayList<>();
        todo.get("items")
                .forEach(
                        i -> {
                            if ("NEUTRALITY_GAP".equals(i.get("kind").asText())) {
                                out.add(i.get("title").asText() + " : " + i.get("detail").asText());
                            }
                        });
        return out;
    }

    /**
     * EX-AGT-111 : sur le portail commun, chaque recherche de l'assistant compte les annonces
     * citées par annonceur, chaque dossier créé compte un visiteur transmis, chaque passage de main
     * refusé compte un refus. Les particuliers sont comptés ensemble. Le domaine d'une agence
     * n'entre pas dans la mesure, et une demande qui complète un dossier ouvert ne compte pas deux
     * fois.
     */
    @Test
    void commonPortal_countsCitedListingsTransmittedAndRefusedVisitorsByAdvertiser()
            throws Exception {
        agency(A, "Immo Neutre A", true);
        agency(B, "Immo Neutre B", true);
        agency(C, "Immo Neutre C", false);
        CustomDomainMappingEntity m = new CustomDomainMappingEntity();
        m.setOrgId(A);
        m.setDomain(DOMAIN_A);
        m.setDnsConfigured(true);
        m.setStatus("active");
        domains.save(m);
        Annonce ofA = annonce(A, "Appartement A");
        for (int i = 1; i <= 4; i++) {
            annonce(B, "Appartement B" + i);
        }
        Annonce ofC = annonce(C, "Appartement C");
        Annonce ofOwner = annonce(OWNER, "Appartement d'un particulier");
        ofOwner.setPublisherKind("OWNER");

        search(COMMON).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(7));
        assertThat(counted(A)).containsExactly(1, 0, 0);
        assertThat(counted(B)).containsExactly(4, 0, 0);
        assertThat(counted(C)).containsExactly(1, 0, 0);
        assertThat(counted("OWNERS")).containsExactly(1, 0, 0);
        // Aucun compteur au nom d'un particulier.
        assertThat(counted(OWNER)).isEmpty();

        // Une seconde recherche s'ajoute ; celle du domaine de l'agence n'entre pas dans la mesure.
        search(COMMON).andExpect(status().isOk());
        search(DOMAIN_A).andExpect(jsonPath("$.totalElements").value(1));
        assertThat(counted(A)).containsExactly(2, 0, 0);
        assertThat(counted(B)).containsExactly(8, 0, 0);

        handoff(ofA.getId(), "+212600000001", COMMON).andExpect(status().isCreated());
        // Le même visiteur, la même annonce : le dossier est complété, pas un visiteur de plus.
        handoff(ofA.getId(), "+212600000001", COMMON).andExpect(status().isCreated());
        // Depuis le domaine de l'agence : transmis à l'agence, hors de la mesure du portail commun.
        handoff(ofA.getId(), "+212600000002", DOMAIN_A).andExpect(status().isCreated());
        handoff(ofOwner.getId(), "+212600000003", COMMON).andExpect(status().isCreated());
        // L'agence C n'a pas allumé son assistant : refus, rien n'est créé, le refus est compté.
        handoff(ofC.getId(), "+212600000004", COMMON)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("ASSISTANT_OFF")));
        assertThat(counted(A)).containsExactly(2, 1, 0);
        assertThat(counted("OWNERS")).containsExactly(2, 1, 0);
        assertThat(counted(C)).containsExactly(2, 0, 1);

        // La mesure : deux visiteurs transmis ne suffisent pas à juger, aucune alerte.
        JsonNode measure = json(NEUTRALITY);
        assertThat(measure.get("days").asInt()).isEqualTo(30);
        assertThat(measure.get("threshold").asInt()).isEqualTo(20);
        assertThat(measure.get("cited").asInt()).isEqualTo(14);
        assertThat(measure.get("handoffs").asInt()).isEqualTo(2);
        assertThat(measure.get("refused").asInt()).isEqualTo(1);
        assertThat(measure.get("measured").asBoolean()).isFalse();
        assertThat(measure.get("beyond").asBoolean()).isFalse();
        assertThat(row(measure, B).get("name").asText()).isEqualTo("Immo Neutre B");
        assertThat(row(measure, B).get("citedShare").asInt()).isEqualTo(57);
        assertThat(row(measure, null).get("advertiser").isNull()).isTrue();
        assertThat(row(measure, null).get("name").isNull()).isTrue();
        assertThat(measure.toString()).doesNotContain(OWNER).doesNotContain("Visiteur");
        assertThat(gaps("SUPER_ADMIN")).isEmpty();

        // Les volumes : des nombres par agence, le portail commun à part.
        JsonNode volumes = json(VOLUMES);
        assertThat(volumes.get("common").get("handoffs").asInt()).isEqualTo(2);
        assertThat(volumes.get("common").get("refused").asInt()).isEqualTo(1);
        JsonNode rowA = agencyRow(volumes, A);
        assertThat(rowA.get("name").asText()).isEqualTo("Immo Neutre A");
        assertThat(rowA.get("assistant").asText()).isEqualTo("ON_NO_AI");
        assertThat(rowA.get("handoffs").asInt()).isEqualTo(2);
        assertThat(rowA.get("refused").asInt()).isZero();
        JsonNode rowC = agencyRow(volumes, C);
        assertThat(rowC.get("assistant").asText()).isEqualTo("OFF");
        assertThat(rowC.get("handoffs").asInt()).isZero();
        assertThat(rowC.get("refused").asInt()).isEqualTo(1);
        // Ni particulier, ni contenu, ni coordonnée dans la table des agences.
        assertThat(volumes.toString())
                .doesNotContain(OWNER)
                .doesNotContain("Visiteur")
                .doesNotContain("+2126");
    }

    /**
     * CA-AGT-054 : A a 20 % des annonces citées et 60 % des visiteurs transmis sur 30 jours. La
     * mesure rend ces deux parts et l'écart, 40 points ; au-delà du seuil de 20 points, une ligne «
     * À traiter » s'ouvre pour l'équipe Atlas seule. Un jour plus ancien que la période ne compte
     * pas. Quand l'écart repasse sous le seuil, la ligne part : rien n'est enregistré.
     */
    @Test
    void gapBeyondTwentyPointsOverThirtyDays_opensATodoLineForAtlasOnly() throws Exception {
        agency(A, "Immo Neutre A", true);
        agency(B, "Immo Neutre B", true);
        day(A, 0, 12, 7);
        day(A, 29, 8, 5);
        day(B, 3, 80, 8);
        // Hors de la période : ce jour renverserait la mesure s'il comptait.
        day(B, 30, 500, 500);

        JsonNode measure = json(NEUTRALITY);
        assertThat(measure.get("cited").asInt()).isEqualTo(100);
        assertThat(measure.get("handoffs").asInt()).isEqualTo(20);
        assertThat(measure.get("measured").asBoolean()).isTrue();
        assertThat(measure.get("beyond").asBoolean()).isTrue();
        JsonNode rowA = row(measure, A);
        assertThat(rowA.get("citedShare").asInt()).isEqualTo(20);
        assertThat(rowA.get("handoffShare").asInt()).isEqualTo(60);
        assertThat(rowA.get("gap").asInt()).isEqualTo(40);
        assertThat(rowA.get("beyond").asBoolean()).isTrue();
        JsonNode rowB = row(measure, B);
        assertThat(rowB.get("citedShare").asInt()).isEqualTo(80);
        assertThat(rowB.get("handoffShare").asInt()).isEqualTo(40);
        assertThat(rowB.get("gap").asInt()).isEqualTo(-40);
        assertThat(rowB.get("beyond").asBoolean()).isTrue();

        assertThat(gaps("SUPER_ADMIN"))
                .containsExactlyInAnyOrder(
                        "Immo Neutre A : 60 % des visiteurs transmis pour 20 % des annonces, soit"
                                + " 40 points d'écart sur 30 jours",
                        "Immo Neutre B : 40 % des visiteurs transmis pour 80 % des annonces, soit"
                                + " 40 points d'écart sur 30 jours");
        // Le modérateur lit « À traiter », pas la neutralité.
        assertThat(gaps("MODERATOR")).isEmpty();

        // Une période plus courte se demande ; elle est bornée à 90 jours.
        assertThat(json(NEUTRALITY + "?days=7").get("handoffs").asInt()).isEqualTo(15);
        assertThat(json(NEUTRALITY + "?days=4000").get("days").asInt()).isEqualTo(90);

        // L'écart repasse sous le seuil : A 30 % des annonces, 40 % des visiteurs, 10 points.
        jdbc.update(
                "update portal_assistant_advertiser_day set cited = 38, handoffs = 18"
                        + " where advertiser = ? and on_day = ?",
                B,
                TODAY.minusDays(3));
        jdbc.update(
                "update portal_assistant_advertiser_day set cited = 4 where advertiser = ?"
                        + " and on_day = ?",
                A,
                TODAY.minusDays(29));
        JsonNode after = json(NEUTRALITY);
        assertThat(row(after, A).get("gap").asInt()).isEqualTo(10);
        assertThat(after.get("beyond").asBoolean()).isFalse();
        assertThat(gaps("SUPER_ADMIN")).isEmpty();
    }

    /**
     * D-AGT-17 : le seuil est de 20 points, et c'est au-delà qu'il alerte. À 20 points juste, rien
     * ; à 21, la ligne s'ouvre. Les particuliers, comptés ensemble, y sont nommés « Particuliers ».
     */
    @Test
    void exactlyTwentyPoints_staysWithinTheThreshold() throws Exception {
        agency(A, "Immo Neutre A", true);
        day("OWNERS", 1, 20, 40);
        day(A, 1, 80, 60);
        JsonNode measure = json(NEUTRALITY);
        assertThat(row(measure, null).get("gap").asInt()).isEqualTo(20);
        assertThat(measure.get("beyond").asBoolean()).isFalse();
        assertThat(gaps("SUPER_ADMIN")).isEmpty();

        jdbc.update(
                "update portal_assistant_advertiser_day set handoffs = 41 where advertiser ="
                        + " 'OWNERS'");
        jdbc.update(
                "update portal_assistant_advertiser_day set handoffs = 59 where advertiser = ?", A);
        assertThat(row(json(NEUTRALITY), null).get("beyond").asBoolean()).isTrue();
        assertThat(gaps("SUPER_ADMIN"))
                .contains(
                        "Particuliers : 41 % des visiteurs transmis pour 20 % des annonces, soit"
                                + " 21 points d'écart sur 30 jours");
    }

    /**
     * Sous 20 visiteurs transmis sur la période, la mesure se lit mais n'alerte pas : trois
     * visiteurs ne disent rien d'une part.
     */
    @Test
    void tooFewTransmittedVisitors_noAlert() throws Exception {
        agency(A, "Immo Neutre A", true);
        agency(B, "Immo Neutre B", true);
        day(A, 1, 10, 19);
        day(B, 1, 90, 0);

        JsonNode measure = json(NEUTRALITY);
        assertThat(measure.get("measured").asBoolean()).isFalse();
        assertThat(measure.get("minHandoffs").asInt()).isEqualTo(20);
        assertThat(row(measure, A).get("gap").asInt()).isEqualTo(90);
        assertThat(row(measure, A).get("beyond").asBoolean()).isFalse();
        assertThat(gaps("SUPER_ADMIN")).isEmpty();
    }

    /**
     * CA-AGT-054 : un administrateur d'agence reçoit 403 sur la mesure comme sur les volumes ; le
     * manager, l'agent, le modérateur et le comptable aussi. EX-AGT-112 et 113 : ces adresses ne
     * portent aucune écriture, l'équipe Atlas n'y allume rien.
     */
    @Test
    void otherRoles_areRefused_andNothingIsWrittenThere() throws Exception {
        for (String role : List.of("ADMIN", "MANAGER", "AGENT", "MODERATOR", "ACCOUNTANT")) {
            read(NEUTRALITY, role).andExpect(status().isForbidden());
            read(VOLUMES, role).andExpect(status().isForbidden());
        }
        for (String path : List.of(NEUTRALITY, VOLUMES)) {
            for (var write : List.of(put(path), post(path))) {
                mockMvc.perform(
                                write.header(TENANT_HEADER, PLATFORM)
                                        .with(asUser(PLATFORM, "super-1", "SUPER_ADMIN"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"enabled\":true}"))
                        .andExpect(status().isMethodNotAllowed());
            }
        }
    }

    // Cas sans objet pour ces routes de lecture :
    // - 400, rejeu : aucune écriture ; une période hors bornes est ramenée entre 1 et 90 jours.
    // - 404 autre agence, 404 agent restreint : la mesure n'appartient à aucune agence et aucune
    //   agence ne la lit.
    // - 402 lecture seule, 403 module fermé : l'équipe Atlas n'a ni forfait ni module.
}
