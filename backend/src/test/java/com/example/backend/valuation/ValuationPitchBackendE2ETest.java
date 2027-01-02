package com.example.backend.valuation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.billing.Plan;
import com.example.backend.brain.BrainClientService;
import com.example.backend.dto.AnnonceCreateRequest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-33, lot 4.2 : argumentaire d'une estimation et avis de valeur en PDF. L'IA rédige le texte,
 * jamais un chiffre (EX-AGT-087) ; le PDF ne cite aucun autre annonceur (EX-AGT-088) ; le
 * particulier garde son repère de prix, sans PDF ni texte de l'IA (EX-AGT-090).
 *
 * <p>Le modèle n'est jamais appelé : {@link BrainClientService} est remplacé, et ce qu'il aurait
 * reçu est lu sur l'appel.
 *
 * <p>Données invalides (400) : sans objet pour les routes du PDF, qui n'ont pas de corps.
 */
@BackendE2ETest
class ValuationPitchBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-VP-A";
    private static final String B = "ORG-VP-B";
    private static final String B_NAME = "Agence " + B;
    private static final String B_TITLE = "Appartement de Rivale Immo";
    private static final String AGENT_1 = "u-agent-1";
    private static final String AGENT_2 = "u-agent-2";

    /** Le texte sans IA des huit comparables de {@link #rivals}. */
    private static final String PLAIN =
            "Le bien est estimé entre 1 180 000 et 1 530 000 MAD, avec une médiane de 1 350 000 MAD,"
                    + " soit 13 500 MAD par m². Le calcul s’appuie sur 8 annonces comparables dans le"
                    + " quartier Maârif. Aucune correction de surface, d’étage ou d’état ne"
                    + " s’applique.";

    private static final String AI_TEXT =
            "Cet appartement de 100 m² se situe au cœur de la fourchette observée à Maârif, entre"
                    + " 1 180 000 et 1 530 000 MAD. Sa surface, égale à la médiane des 8 biens"
                    + " comparables, soutient un prix affiché autour de 1 350 000 MAD, soit 13 500"
                    + " MAD par m².";

    @Autowired private AgencyStates agencies;
    @Autowired private AgentsService agents;
    @Autowired private ValuationPdfRepository pdfs;
    @Autowired private OrganizationRepository organizations;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    @MockitoBean private BrainClientService brain;

    @BeforeEach
    void agenciesWithTheAgentOn() throws Exception {
        agencies.active(A);
        agencies.active(B);
        agencies.moduleOn(A, Feature.MODULE_AGENT_VALUATION);
        agencies.trialPassed(A, "VALUATION");
        agent("{\"enabled\":true}");
        when(brain.writeValuationPitch(any())).thenReturn(Optional.of(AI_TEXT));
    }

    // ── Gestes ────────────────────────────────────────────────────────────────

    private void agent(String change) throws Exception {
        mockMvc.perform(
                        put("/api/v1/agents/valuation")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(change))
                .andExpect(status().isOk());
    }

    /** L'agence allume l'IA générative, puis l'IA de l'agent « Estimation du bien ». */
    /**
     * Le niveau d'une agence est gardé 30 secondes en mémoire, hors transaction : un test qui a
     * fait payer l'agence le rend à l'essai, pour ne rien laisser au test suivant.
     */
    @AfterEach
    void backToTheTrial() {
        agencies.active(A);
    }

    private void aiOn() throws Exception {
        // L'IA de l'estimation n'est pas donnée pendant l'essai (EX-AGT-128) : l'agence paie.
        agencies.paying(A, Plan.AGENCE);
        agencies.aiOn(A);
        fresh();
        agent("{\"ai\":true}");
        assertThat(agents.aiAllowed(A, AgentKey.VALUATION)).isTrue();
    }

    private static AnnonceCreateRequest flat(String district, double surface, long price) {
        AnnonceCreateRequest r = new AnnonceCreateRequest();
        r.setTitle("Appartement à estimer");
        r.setDescription(
                "Bel appartement de 3 pièces, cuisine équipée, deux chambres, parking en sous-sol,"
                        + " ascenseur et gardien, à deux pas du tramway.");
        r.setType(AnnonceType.SALE);
        r.setCategory("Appartement");
        r.setAddress("12 rue des Oliviers");
        r.setCity("Casablanca");
        r.setDistrict(district);
        r.setSurface(surface);
        r.setPrice(BigDecimal.valueOf(price));
        r.setCurrency("MAD");
        r.setFloor(2);
        r.setPropertyCondition("bon_etat");
        r.setPhotos(
                List.of(
                        "https://cdn.example.ma/1.jpg",
                        "https://cdn.example.ma/2.jpg",
                        "https://cdn.example.ma/3.jpg"));
        return r;
    }

    private long published(String orgId, String agent, AnnonceCreateRequest r) throws Exception {
        String body =
                mockMvc.perform(
                                post("/api/v1/annonces")
                                        .header(TENANT_HEADER, orgId)
                                        .with(asUser(orgId, agent, "AGENT"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(r)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = objectMapper.readTree(body).get("id").asLong();
        mockMvc.perform(
                        post("/api/v1/annonces/{id}/transitions", id)
                                .header(TENANT_HEADER, orgId)
                                .with(asUser(orgId, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"transitionCode\":\"ANN_T_PUBLISH\"}"))
                .andExpect(status().isOk());
        return id;
    }

    /** {@code count} annonces de B de 100 m² dans le quartier, de 10 000 DH le m² en montant. */
    private void rivals(String district, int count) throws Exception {
        for (int i = 0; i < count; i++) {
            AnnonceCreateRequest r = flat(district, 100, 1_000_000L + i * 100_000L);
            r.setTitle(B_TITLE);
            published(B, "u-b-agent", r);
        }
    }

    private long subject(String agent) throws Exception {
        return published(A, agent, flat("Maârif", 100, 1_500_000));
    }

    private ResultActions estimate(long annonceId, String body) throws Exception {
        return mockMvc.perform(
                post("/api/v1/annonces/{id}/valuations", annonceId)
                        .header(TENANT_HEADER, A)
                        .with(asUser(A, "u-admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private long estimated(long annonceId) throws Exception {
        return json(estimate(annonceId, "{}").andExpect(status().isCreated())).get("id").asLong();
    }

    private ResultActions read(long id) throws Exception {
        return mockMvc.perform(
                get("/api/v1/valuations/{id}", id)
                        .header(TENANT_HEADER, A)
                        .with(asUser(A, "u-admin", "ADMIN")));
    }

    private ResultActions pdfContent(String orgId, String user, String role, long id)
            throws Exception {
        return mockMvc.perform(
                get("/api/v1/valuations/{id}/pdf", id)
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, user, role)));
    }

    private ResultActions pdf(String orgId, String user, String role, long id) throws Exception {
        return mockMvc.perform(
                post("/api/v1/valuations/{id}/pdf", id)
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, user, role)));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private static String spaces(String text) {
        return text.replace('\u00a0', ' ');
    }

    private static ResultActions refused(ResultActions r, int status, String code)
            throws Exception {
        return r.andExpect(status().is(status))
                .andExpect(jsonPath("$.detail").value(containsString(code)));
    }

    /** Relit depuis la base, pas depuis la session du test. */
    private void fresh() {
        entityManager.flush();
        entityManager.clear();
    }

    private Map<String, Object> row(long valuationId) {
        fresh();
        return jdbc.queryForMap(
                "SELECT pitch, pitch_by_ai, pitch_rejection FROM valuation WHERE id = ?",
                valuationId);
    }

    private long pdfRows() {
        fresh();
        return jdbc.queryForObject("SELECT COUNT(*) FROM valuation_pdf", Long.class);
    }

    private void restrict(boolean on) throws Exception {
        fresh();
        mockMvc.perform(
                        put("/api/v1/team/settings")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"restrictAgentsToOwnDossiers\":" + on + "}"))
                .andExpect(status().isOk());
        fresh();
    }

    // ── Argumentaire ──────────────────────────────────────────────────────────

    /**
     * Sans IA pour l'agent : le texte est construit du calcul, aucun modèle n'est appelé. Sans
     * chiffre, aucun texte (EX-AGT-083).
     */
    @Test
    void withoutAiThePitchIsBuiltFromTheCalculationAndNoModelIsCalled() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        rivals("Gauthier", 2);

        JsonNode done = json(estimate(id, "{}").andExpect(status().isCreated()));

        assertThat(spaces(done.get("pitch").asText())).isEqualTo(PLAIN);
        assertThat(done.get("pitchByAi").asBoolean()).isFalse();
        assertThat(done.get("pitchRejection").isNull()).isTrue();
        Map<String, Object> kept = row(done.get("id").asLong());
        assertThat(spaces((String) kept.get("PITCH"))).isEqualTo(PLAIN);
        assertThat(kept.get("PITCH_BY_AI")).isEqualTo(false);
        assertThat(json(read(done.get("id").asLong()).andExpect(status().isOk()))).isEqualTo(done);

        estimate(id, "{\"district\":\"Gauthier\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.median").value(nullValue()))
                .andExpect(jsonPath("$.pitch").value(nullValue()))
                .andExpect(jsonPath("$.pitchByAi").value(false));
        verify(brain, never()).writeValuationPitch(any());
    }

    /**
     * IA permise : le texte du modèle est gardé quand il ne cite que le calcul. Le modèle reçoit le
     * calcul et rien d'autre (R-IA-08) : aucune annonce comparable, rien de l'agence B.
     */
    @Test
    void anAiTextThatOnlyCitesTheCalculationIsKeptAndTheModelOnlyReceivedTheCalculation()
            throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        aiOn();

        JsonNode done = json(estimate(id, "{}").andExpect(status().isCreated()));

        assertThat(done.get("pitch").asText()).isEqualTo(AI_TEXT);
        assertThat(done.get("pitchByAi").asBoolean()).isTrue();
        assertThat(done.get("pitchRejection").isNull()).isTrue();
        Map<String, Object> kept = row(done.get("id").asLong());
        assertThat(kept.get("PITCH")).isEqualTo(AI_TEXT);
        assertThat(kept.get("PITCH_BY_AI")).isEqualTo(true);
        assertThat(kept.get("PITCH_REJECTION")).isNull();
        // Relue, l'estimation est identique : le modèle n'est pas rappelé (EX-AGT-089).
        assertThat(json(read(done.get("id").asLong()).andExpect(status().isOk()))).isEqualTo(done);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> sent = ArgumentCaptor.forClass(Map.class);
        verify(brain, times(1)).writeValuationPitch(sent.capture());
        assertThat(sent.getValue().keySet())
                .containsExactlyInAnyOrder(
                        "type_bien",
                        "transaction",
                        "ville",
                        "quartier",
                        "zone",
                        "surface",
                        "etage",
                        "etat",
                        "fourchette_basse",
                        "mediane",
                        "fourchette_haute",
                        "prix_m2",
                        "devise",
                        "comparables",
                        "fiabilite",
                        "corrections");
        assertThat(sent.getValue())
                .containsEntry("mediane", 1_350_000L)
                .containsEntry("comparables", 8)
                .containsEntry("fiabilite", "bonne");
        String body = objectMapper.writeValueAsString(sent.getValue());
        assertThat(body)
                .doesNotContain(B)
                .doesNotContain(B_TITLE)
                .doesNotContain("u-b-agent")
                .doesNotContain("Appartement à estimer")
                .doesNotContain("annonceId")
                .doesNotContain(A);
    }

    /**
     * CA-AGT-045 : le texte de l'IA cite un montant absent du calcul. Il est écarté, le texte sans
     * IA est gardé et {@code pitch_by_ai} est faux.
     */
    @Test
    void anAiTextWithAnAmountThatIsNotInTheCalculationIsDiscarded() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        aiOn();
        when(brain.writeValuationPitch(any()))
                .thenReturn(
                        Optional.of(
                                "Ce bien de 100 m² peut se vendre 1 400 000 MAD, au milieu de la"
                                        + " fourchette."));

        JsonNode done = json(estimate(id, "{}").andExpect(status().isCreated()));

        assertThat(spaces(done.get("pitch").asText())).isEqualTo(PLAIN);
        assertThat(done.get("pitchByAi").asBoolean()).isFalse();
        assertThat(done.get("pitchRejection").asText()).isEqualTo("AMOUNT");
        assertThat(done.toString()).doesNotContain("1 400 000").doesNotContain("1400000");
        Map<String, Object> kept = row(done.get("id").asLong());
        assertThat(spaces((String) kept.get("PITCH"))).isEqualTo(PLAIN);
        assertThat(kept.get("PITCH_BY_AI")).isEqualTo(false);
        assertThat(kept.get("PITCH_REJECTION")).isEqualTo("AMOUNT");
        assertThat(json(read(done.get("id").asLong()).andExpect(status().isOk()))).isEqualTo(done);
    }

    /** EX-AGT-087 : le texte de l'IA nomme l'agence B, dont une annonce a servi au calcul. */
    @Test
    void anAiTextThatNamesAnotherAdvertiserIsDiscarded() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        aiOn();
        when(brain.writeValuationPitch(any()))
                .thenReturn(
                        Optional.of(
                                "Ce bien de 100 m² est mieux placé que ceux de l’"
                                        + B_NAME.toLowerCase()
                                        + "."));

        JsonNode done = json(estimate(id, "{}").andExpect(status().isCreated()));

        assertThat(spaces(done.get("pitch").asText())).isEqualTo(PLAIN);
        assertThat(done.get("pitchByAi").asBoolean()).isFalse();
        assertThat(done.get("pitchRejection").asText()).isEqualTo("ADVERTISER");
        assertThat(done.toString().toLowerCase()).doesNotContain(B.toLowerCase());
        assertThat(row(done.get("id").asLong()).get("PITCH_REJECTION")).isEqualTo("ADVERTISER");
    }

    /**
     * Le modèle ne répond pas : le texte sans IA, sans rien d'écarté. L'agence a coupé à l'IA la
     * lecture des prix de ses annonces : le modèle n'est pas appelé.
     */
    @Test
    void aSilentModelOrACutFieldLeavesThePlainText() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        aiOn();
        when(brain.writeValuationPitch(any())).thenReturn(Optional.empty());

        JsonNode silent = json(estimate(id, "{}").andExpect(status().isCreated()));

        assertThat(spaces(silent.get("pitch").asText())).isEqualTo(PLAIN);
        assertThat(silent.get("pitchByAi").asBoolean()).isFalse();
        assertThat(silent.get("pitchRejection").isNull()).isTrue();
        verify(brain, times(1)).writeValuationPitch(any());

        when(brain.writeValuationPitch(any())).thenReturn(Optional.of(AI_TEXT));
        agencies.ai(A, Map.of("fieldsOff", List.of("PRICE")));
        fresh();
        JsonNode cut = json(estimate(id, "{}").andExpect(status().isCreated()));

        assertThat(spaces(cut.get("pitch").asText())).isEqualTo(PLAIN);
        assertThat(cut.get("pitchByAi").asBoolean()).isFalse();
        verify(brain, times(1)).writeValuationPitch(any());
    }

    /**
     * Une estimation d'avant l'argumentaire n'a pas de texte gardé : lue, elle rend le texte sans
     * IA, reconstruit du calcul gardé, le même à chaque lecture.
     */
    @Test
    void anEstimationKeptBeforeThePitchIsReadWithThePlainText() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        long valuationId = estimated(id);
        fresh();
        jdbc.update("UPDATE valuation SET pitch = NULL WHERE id = ?", valuationId);

        JsonNode first = json(read(valuationId).andExpect(status().isOk()));
        fresh();
        JsonNode second = json(read(valuationId).andExpect(status().isOk()));

        assertThat(spaces(first.get("pitch").asText())).isEqualTo(PLAIN);
        assertThat(first.get("pitchByAi").asBoolean()).isFalse();
        assertThat(second).isEqualTo(first);
    }

    /**
     * La base refuse un texte sans chiffre, un texte écarté qui serait « rédigé par l'IA » et une
     * raison inconnue.
     */
    @Test
    void theDatabaseRefusesAPitchWithoutAFigureAndARejectedTextWrittenByAi() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        rivals("Gauthier", 2);
        long withFigure = estimated(id);
        long withoutFigure =
                json(estimate(id, "{\"district\":\"Gauthier\"}").andExpect(status().isCreated()))
                        .get("id")
                        .asLong();
        fresh();

        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "UPDATE valuation SET pitch = 'Un texte.' WHERE id = ?",
                                        withoutFigure))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "UPDATE valuation SET pitch_by_ai = TRUE WHERE id = ?",
                                        withoutFigure))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "UPDATE valuation SET pitch_by_ai = TRUE,"
                                                + " pitch_rejection = 'AMOUNT' WHERE id = ?",
                                        withFigure))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "UPDATE valuation SET pitch_rejection = 'STYLE' WHERE id = ?",
                                        withFigure))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "UPDATE valuation SET pitch = NULL,"
                                                + " pitch_rejection = 'AMOUNT' WHERE id = ?",
                                        withFigure))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Ce que le service écrit passe.
        assertThat(
                        jdbc.update(
                                "UPDATE valuation SET pitch_rejection = 'AMOUNT' WHERE id = ?",
                                withFigure))
                .isEqualTo(1);
    }

    // ── Avis de valeur en PDF ─────────────────────────────────────────────────

    /**
     * EX-AGT-088, CA-AGT-043 : le contenu de l'avis de valeur porte l'en-tête de l'agence et rien
     * d'un autre annonceur. Le produire garde une ligne : qui, quand. Rejouer en garde une seconde
     * : deux fichiers sont sortis.
     */
    @Test
    void theValuationNoticeCarriesTheAgencyAndNothingOfAnotherAdvertiser() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        long valuationId = estimated(id);

        ResultActions content = pdfContent(A, AGENT_1, "AGENT", valuationId);

        content.andExpect(status().isOk())
                .andExpect(jsonPath("$.agency.name").value("Agence " + A))
                .andExpect(jsonPath("$.annonceTitle").value("Appartement à estimer"))
                .andExpect(jsonPath("$.valuation.id").value((int) valuationId))
                .andExpect(jsonPath("$.valuation.median").value(1_350_000))
                .andExpect(jsonPath("$.valuation.basis").value("ASKING_PRICES"));
        JsonNode body = json(content);
        assertThat(spaces(body.get("valuation").get("pitch").asText())).isEqualTo(PLAIN);
        assertThat(body.get("valuation"))
                .isEqualTo(json(read(valuationId).andExpect(status().isOk())));
        assertThat(body.toString())
                .doesNotContain(B)
                .doesNotContain(B_TITLE)
                .doesNotContain("u-b-agent");
        for (JsonNode c : body.get("valuation").get("comparables")) {
            assertThat(c.has("annonceId")).isFalse();
            assertThat(c.has("title")).isFalse();
        }
        assertThat(pdfRows()).isZero();

        pdf(A, AGENT_1, "AGENT", valuationId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.valuationId").value((int) valuationId))
                .andExpect(jsonPath("$.createdByName").value(AGENT_1))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
        fresh();
        List<ValuationPdf> kept = pdfs.findAll();
        assertThat(kept).hasSize(1);
        assertThat(kept.get(0).getOrgId()).isEqualTo(A);
        assertThat(kept.get(0).getValuationId()).isEqualTo(valuationId);
        assertThat(kept.get(0).getCreatedBy()).isEqualTo(AGENT_1);
        assertThat(kept.get(0).getCreatedAt()).isNotNull();

        pdf(A, "u-manager", "MANAGER", valuationId).andExpect(status().isCreated());
        assertThat(pdfRows()).isEqualTo(2);
    }

    /** Une estimation sans chiffre ne donne pas d'avis de valeur : 409, rien n'est gardé. */
    @Test
    void anEstimationWithoutAFigureGivesNoNotice() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 2);
        long valuationId = estimated(id);

        refused(pdfContent(A, "u-admin", "ADMIN", valuationId), 409, "VALUATION_NO_FIGURE");
        refused(pdf(A, "u-admin", "ADMIN", valuationId), 409, "VALUATION_NO_FIGURE");
        assertThat(pdfRows()).isZero();
    }

    /**
     * Une autre agence : 404, même avec le module. Un agent limité à ses dossiers : 404 sur
     * l'annonce d'un collègue. Le comptable et le particulier : 403 (EX-AGT-090).
     */
    @Test
    void anotherAgencyALimitedAgentTheAccountantAndTheOwnerGetNoNotice() throws Exception {
        agencies.moduleOn(B, Feature.MODULE_AGENT_VALUATION);
        long id = subject(AGENT_2);
        rivals("Maârif", 8);
        long valuationId = estimated(id);

        pdfContent(B, "u-b", "ADMIN", valuationId).andExpect(status().isNotFound());
        pdf(B, "u-b", "ADMIN", valuationId).andExpect(status().isNotFound());

        restrict(true);
        try {
            pdfContent(A, AGENT_1, "AGENT", valuationId).andExpect(status().isNotFound());
            pdf(A, AGENT_1, "AGENT", valuationId).andExpect(status().isNotFound());
            pdfContent(A, AGENT_2, "AGENT", valuationId).andExpect(status().isOk());
        } finally {
            restrict(false);
        }

        pdfContent(A, "u-compta", "ACCOUNTANT", valuationId).andExpect(status().isForbidden());
        pdf(A, "u-compta", "ACCOUNTANT", valuationId).andExpect(status().isForbidden());
        pdfContent(A, "u-owner", "OWNER", valuationId).andExpect(status().isForbidden());
        pdf(A, "u-owner", "OWNER", valuationId).andExpect(status().isForbidden());
        assertThat(pdfRows()).isZero();
    }

    /**
     * Module fermé : 403. Agent IA éteint : l'avis de valeur déjà possible se lit, on n'en produit
     * plus (409). Lecture seule : on lit, on n'en produit pas (402).
     */
    @Test
    void aClosedModuleRefusesAndAnAgentOffOrAReadOnlyAgencyProducesNoNotice() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        long valuationId = estimated(id);

        agencies.moduleOff(A, Feature.MODULE_AGENT_VALUATION);
        try {
            refused(pdfContent(A, "u-admin", "ADMIN", valuationId), 403, "FEATURE_DISABLED");
            refused(pdf(A, "u-admin", "ADMIN", valuationId), 403, "FEATURE_DISABLED");
        } finally {
            agencies.moduleOn(A, Feature.MODULE_AGENT_VALUATION);
        }

        agent("{\"enabled\":false}");
        try {
            pdfContent(A, "u-admin", "ADMIN", valuationId).andExpect(status().isOk());
            refused(pdf(A, "u-admin", "ADMIN", valuationId), 409, "AGENT_OFF");
        } finally {
            agent("{\"enabled\":true}");
        }

        agencies.readOnly(A);
        try {
            pdfContent(A, "u-admin", "ADMIN", valuationId).andExpect(status().isOk());
            refused(pdf(A, "u-admin", "ADMIN", valuationId), 402, "SUBSCRIPTION_READ_ONLY");
        } finally {
            agencies.active(A);
        }
        assertThat(pdfRows()).isZero();
    }

    /**
     * L'équipe Atlas, avec un accès support ouvert sur l'agence : elle lit l'estimation et le
     * contenu de l'avis de valeur, elle n'estime pas et ne produit pas de PDF.
     */
    @Test
    void theAtlasTeamWithASupportAccessReadsAndProducesNothing() throws Exception {
        String platform = "ORG-VP-ATLAS";
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        long valuationId = estimated(id);
        fresh();
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM valuation", Long.class);

        mockMvc.perform(
                        get("/api/v1/valuations/{id}", valuationId)
                                .header(TENANT_HEADER, A)
                                .with(asUser(platform, "super-1", "SUPER_ADMIN", "ADMIN")))
                .andExpect(status().isForbidden());

        mockMvc.perform(
                        post("/api/v1/admin/support-access")
                                .header(TENANT_HEADER, platform)
                                .with(asUser(platform, "super-1", "SUPER_ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                Map.of(
                                                        "orgId",
                                                        A,
                                                        "reason",
                                                        "Avis de valeur illisible, ticket 4821"))))
                .andExpect(status().is2xxSuccessful());

        mockMvc.perform(
                        get("/api/v1/valuations/{id}/pdf", valuationId)
                                .header(TENANT_HEADER, A)
                                .with(asUser(platform, "super-1", "SUPER_ADMIN", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valuation.median").value(1_350_000));
        mockMvc.perform(
                        post("/api/v1/valuations/{id}/pdf", valuationId)
                                .header(TENANT_HEADER, A)
                                .with(asUser(platform, "super-1", "SUPER_ADMIN", "ADMIN")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUPPORT_READ_ONLY"));
        mockMvc.perform(
                        post("/api/v1/annonces/{id}/valuations", id)
                                .header(TENANT_HEADER, A)
                                .with(asUser(platform, "super-1", "SUPER_ADMIN", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUPPORT_READ_ONLY"));

        assertThat(pdfRows()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM valuation", Long.class))
                .isEqualTo(before);
    }

    // ── Le particulier ────────────────────────────────────────────────────────

    /**
     * CA-AGT-047 : le particulier reçoit 403 sur les routes d'estimation et garde son repère de
     * prix, qui ne porte ni texte, ni avis de valeur.
     */
    @Test
    void theOwnerKeepsHisPriceReferenceWithoutPitchOrNotice() throws Exception {
        String owner = "ORG-VP-OWNER";
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(owner);
        o.setOrgType(OrganizationEntity.TYPE_OWNER);
        o.setDisplayName("Nadia B.");
        organizations.saveAndFlush(o);
        rivals("Maârif", 8);
        long annonceId = subject(AGENT_1);
        long valuationId = estimated(annonceId);

        Map<String, Object> property = new HashMap<>();
        property.put("title", "Appartement de Nadia");
        property.put("propertyType", "Appartement");
        property.put("transactionType", "SALE");
        property.put("city", "Casablanca");
        property.put("district", "Maârif");
        property.put("surface", 100);
        long propertyId =
                json(mockMvc.perform(
                                        post("/api/v1/owner/properties")
                                                .header(TENANT_HEADER, owner)
                                                .with(asUser(owner, "u-nadia", "OWNER"))
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(property)))
                                .andExpect(status().isCreated()))
                        .get("id")
                        .asLong();

        ResultActions reference =
                mockMvc.perform(
                        get("/api/v1/owner/properties/{id}/price-reference", propertyId)
                                .header(TENANT_HEADER, owner)
                                .with(asUser(owner, "u-nadia", "OWNER")));

        reference
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.basis").isNotEmpty());
        JsonNode body = json(reference);
        assertThat(body.has("pitch")).isFalse();
        assertThat(body.has("pitchByAi")).isFalse();
        assertThat(body.has("comparablesList")).isFalse();
        assertThat(body.toString()).doesNotContain(B).doesNotContain(B_TITLE);

        for (ResultActions refusedRoute :
                List.of(
                        mockMvc.perform(
                                get("/api/v1/valuations/{id}", valuationId)
                                        .header(TENANT_HEADER, owner)
                                        .with(asUser(owner, "u-nadia", "OWNER"))),
                        mockMvc.perform(
                                get("/api/v1/valuations/{id}/pdf", valuationId)
                                        .header(TENANT_HEADER, owner)
                                        .with(asUser(owner, "u-nadia", "OWNER"))),
                        mockMvc.perform(
                                post("/api/v1/valuations/{id}/pdf", valuationId)
                                        .header(TENANT_HEADER, owner)
                                        .with(asUser(owner, "u-nadia", "OWNER"))),
                        mockMvc.perform(
                                get("/api/v1/annonces/{id}/valuations", annonceId)
                                        .header(TENANT_HEADER, owner)
                                        .with(asUser(owner, "u-nadia", "OWNER"))),
                        mockMvc.perform(
                                post("/api/v1/annonces/{id}/valuations", annonceId)
                                        .header(TENANT_HEADER, owner)
                                        .with(asUser(owner, "u-nadia", "OWNER"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{}")))) {
            refusedRoute.andExpect(status().isForbidden());
        }
        assertThat(pdfRows()).isZero();
        verify(brain, never()).writeValuationPitch(any());
    }

    // ── Carte de l'écran Agents IA ────────────────────────────────────────────

    /** Le troisième chiffre de la carte : avis de valeur produits en PDF sur 7 jours. */
    @Test
    void theAgentCardCountsTheNoticesProduced() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        long valuationId = estimated(id);
        pdf(A, AGENT_1, "AGENT", valuationId).andExpect(status().isCreated());
        pdf(A, AGENT_1, "AGENT", valuationId).andExpect(status().isCreated());
        fresh();
        // Un PDF sorti il y a huit jours ne compte plus.
        jdbc.update(
                "INSERT INTO valuation_pdf (org_id, valuation_id, created_by, created_at) VALUES"
                        + " (?, ?, 'u-admin', ?)",
                A,
                valuationId,
                com.example.backend.util.DbTime.toDb(java.time.LocalDateTime.now().minusDays(8)));
        Map<String, Long> figures = new HashMap<>();

        JsonNode cards =
                json(
                        mockMvc.perform(
                                        get("/api/v1/agents")
                                                .header(TENANT_HEADER, A)
                                                .with(asUser(A, "u-admin", "ADMIN")))
                                .andExpect(status().isOk()));
        for (JsonNode card : cards.get("agents")) {
            if ("VALUATION".equals(card.get("key").asText())) {
                for (JsonNode f : card.get("figures")) {
                    figures.put(f.get("code").asText(), f.get("value").asLong());
                }
            }
        }

        assertThat(figures)
                .containsEntry("VALUATIONS", 1L)
                .containsEntry("VALUATIONS_WITHOUT_FIGURE", 0L)
                .containsEntry("VALUATION_PDFS", 2L);
    }

    // ── Ouverture du module (lot 4.3.3) ───────────────────────────────────────

    private ResultActions card() throws Exception {
        fresh();
        return mockMvc.perform(
                get("/api/v1/agents").header(TENANT_HEADER, A).with(asUser(A, "u-admin", "ADMIN")));
    }

    private ResultActions change(String body) throws Exception {
        return mockMvc.perform(
                put("/api/v1/agents/valuation")
                        .header(TENANT_HEADER, A)
                        .with(asUser(A, "u-admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    /**
     * CA-AGT-075 : une agence en essai, annexe IA acceptée, demande l'IA de l'estimation. La carte
     * dit « Allumé sans IA » et pourquoi, l'estimation porte le texte d'Atlas et aucun modèle n'est
     * appelé. L'essai terminé, au niveau Agence, l'IA rédige.
     */
    @Test
    void aTrialAgencyEstimatesWithoutAModelAndGetsTheAiOncePaying() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        agencies.aiOn(A);
        fresh();
        agent("{\"ai\":true}");

        assertThat(agents.aiAllowed(A, AgentKey.VALUATION)).isFalse();
        card().andExpect(status().isOk())
                .andExpect(jsonPath("$.agents[2].key").value("VALUATION"))
                .andExpect(jsonPath("$.agents[2].state").value("ON_NO_AI"))
                .andExpect(jsonPath("$.agents[2].ai").value(true))
                .andExpect(jsonPath("$.agents[2].blockers").value(contains("AI_TRIAL")));
        JsonNode inTrial = json(estimate(id, "{}").andExpect(status().isCreated()));
        assertThat(spaces(inTrial.get("pitch").asText())).isEqualTo(PLAIN);
        assertThat(inTrial.get("pitchByAi").asBoolean()).isFalse();
        assertThat(inTrial.get("pitchRejection").isNull()).isTrue();
        assertThat(row(inTrial.get("id").asLong()).get("PITCH_BY_AI")).isEqualTo(false);
        verify(brain, never()).writeValuationPitch(any());

        agencies.paying(A, Plan.AGENCE);
        try {
            assertThat(agents.aiAllowed(A, AgentKey.VALUATION)).isTrue();
            card().andExpect(jsonPath("$.agents[2].state").value("ON"))
                    .andExpect(jsonPath("$.agents[2].blockers").value(empty()));
            JsonNode paying = json(estimate(id, "{}").andExpect(status().isCreated()));
            assertThat(paying.get("pitch").asText()).isEqualTo(AI_TEXT);
            assertThat(paying.get("pitchByAi").asBoolean()).isTrue();
            verify(brain, times(1)).writeValuationPitch(any());
            // L'estimation de l'essai n'est pas réécrite : elle garde le texte d'Atlas.
            assertThat(json(read(inTrial.get("id").asLong()).andExpect(status().isOk())))
                    .isEqualTo(inTrial);
        } finally {
            agencies.active(A);
        }
    }

    /** Une IA allumée avant le jeu d'essai continue ; un essai manqué la retient (EX-AGT-023). */
    @Test
    void anAiAlreadyOnStaysOnUntilATrialFails() throws Exception {
        aiOn();
        jdbc.update("delete from agent_trial where org_id=?", A);
        assertThat(agents.aiAllowed(A, AgentKey.VALUATION)).isTrue();
        card().andExpect(jsonPath("$.agents[2].state").value("ON"));

        jdbc.update(
                "insert into agent_trial(org_id,agent_key,passed,tested_at) values(?,'VALUATION',false,CURRENT_TIMESTAMP)",
                A);
        assertThat(agents.aiAllowed(A, AgentKey.VALUATION)).isFalse();
        card().andExpect(jsonPath("$.agents[2].state").value("ON_NO_AI"))
                .andExpect(jsonPath("$.agents[2].blockers").value(contains("AI_TEST")));

        // L'agent IA s'éteint et se rallume sans IA ; la redemander exige un essai réussi.
        agent("{\"enabled\":false}");
        agent("{\"enabled\":true}");
        agent("{\"ai\":false}");
        mockMvc.perform(
                        put("/api/v1/agents/valuation")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"ai\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("TRIAL_FAILED")));
        agencies.trialPassed(A, "VALUATION");
        agent("{\"ai\":true}");
        assertThat(agents.aiAllowed(A, AgentKey.VALUATION)).isTrue();
    }

    /** EX-AGT-128 : l'essai ne retient que l'IA de l'estimation, pas celle des autres agents IA. */
    @Test
    void theTrialOnlyHoldsBackTheAiOfTheValuationAgent() throws Exception {
        agencies.aiOn(A);
        fresh();
        agencies.trialPassed(A, "PORTAL");
        mockMvc.perform(
                        put("/api/v1/agents/portal")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true,\"ai\":true}"))
                .andExpect(status().isOk());

        assertThat(agents.aiAllowed(A, AgentKey.PORTAL)).isTrue();
        card().andExpect(jsonPath("$.agents[0].key").value("PORTAL"))
                .andExpect(jsonPath("$.agents[0].state").value("ON"))
                .andExpect(jsonPath("$.agents[0].blockers").value(empty()));
    }

    /**
     * CA-AGT-072 : au niveau Essentiel, la carte est à l'arrêt avec « Agence », allumer répond 409
     * et chaque route d'estimation répond 403 {@code PLAN_UPGRADE_REQUIRED}, y compris pour une
     * estimation déjà faite. Rien n'est supprimé : revenue à un niveau qui l'inclut, l'agence la
     * relit.
     */
    @Test
    void anAgencyBelowThePlanReadsTheCardBlockedAndEveryRouteIsRefused() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        JsonNode done = json(estimate(id, "{}").andExpect(status().isCreated()));
        long valuationId = done.get("id").asLong();
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM valuation", Long.class);

        agencies.paying(A, Plan.ESSENTIEL);
        try {
            card().andExpect(status().isOk())
                    .andExpect(jsonPath("$.agents[2].state").value("BLOCKED"))
                    .andExpect(jsonPath("$.agents[2].blockers").value(contains("PLAN")))
                    .andExpect(jsonPath("$.agents[2].planRequired").value("Agence"));
            change("{\"enabled\":false}").andExpect(status().isOk());
            refused(change("{\"enabled\":true}"), 409, "AGENT_BLOCKED")
                    .andExpect(jsonPath("$.detail").value(containsString("PLAN")));

            String code = "PLAN_UPGRADE_REQUIRED";
            refused(
                    mockMvc.perform(
                            get("/api/v1/annonces/{id}/valuations", id)
                                    .header(TENANT_HEADER, A)
                                    .with(asUser(A, AGENT_1, "PRO"))),
                    403,
                    code);
            refused(estimate(id, "{}"), 403, code);
            refused(read(valuationId), 403, code);
            refused(pdfContent(A, "u-admin", "ADMIN", valuationId), 403, code);
            refused(pdf(A, "u-admin", "ADMIN", valuationId), 403, code);
            // Les deux routes de la bourse aux mandats : le refus tombe avant la lecture de la
            // demande.
            refused(
                    mockMvc.perform(
                            get("/api/v1/marketplace/requests/{id}/valuations", 1)
                                    .header(TENANT_HEADER, A)
                                    .with(asUser(A, AGENT_1, "PRO"))),
                    403,
                    code);
            refused(
                    mockMvc.perform(
                            post("/api/v1/marketplace/requests/{id}/valuations", 1)
                                    .header(TENANT_HEADER, A)
                                    .with(asUser(A, AGENT_1, "PRO"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{}")),
                    403,
                    code);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM valuation", Long.class))
                    .isEqualTo(before);
            assertThat(pdfRows()).isZero();
        } finally {
            agencies.active(A);
        }
        assertThat(json(read(valuationId).andExpect(status().isOk()))).isEqualTo(done);
    }

    /**
     * CA-AGT-073 : l'équipe Atlas coupe le module d'une agence qui a deux estimations et un PDF
     * tracé. Les routes répondent 403 {@code FEATURE_DISABLED}, aucune ligne n'est supprimée ;
     * module rouvert, les deux estimations et la trace sont relues à l'identique, et l'agent IA est
     * tel que l'administrateur l'avait laissé.
     */
    @Test
    void cuttingTheModuleAfterUseKeepsEveryEstimationAndEveryNotice() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 8);
        JsonNode first = json(estimate(id, "{}").andExpect(status().isCreated()));
        JsonNode second =
                json(
                        estimate(id, "{\"floorBand\":\"GROUND\",\"condition\":\"a_renover\"}")
                                .andExpect(status().isCreated()));
        pdf(A, "u-admin", "ADMIN", first.get("id").asLong()).andExpect(status().isCreated());
        long rows = jdbc.queryForObject("SELECT COUNT(*) FROM valuation", Long.class);
        Map<String, Object> notice = jdbc.queryForMap("SELECT * FROM valuation_pdf");

        agencies.moduleOff(A, Feature.MODULE_AGENT_VALUATION);
        try {
            String code = "FEATURE_DISABLED";
            refused(
                    mockMvc.perform(
                            get("/api/v1/annonces/{id}/valuations", id)
                                    .header(TENANT_HEADER, A)
                                    .with(asUser(A, AGENT_1, "PRO"))),
                    403,
                    code);
            refused(estimate(id, "{}"), 403, code);
            refused(read(first.get("id").asLong()), 403, code);
            refused(pdfContent(A, "u-admin", "ADMIN", first.get("id").asLong()), 403, code);
            refused(pdf(A, "u-admin", "ADMIN", first.get("id").asLong()), 403, code);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM valuation", Long.class))
                    .isEqualTo(rows);
            assertThat(pdfRows()).isEqualTo(1);
        } finally {
            agencies.moduleOn(A, Feature.MODULE_AGENT_VALUATION);
        }

        assertThat(json(read(first.get("id").asLong()).andExpect(status().isOk())))
                .isEqualTo(first);
        assertThat(json(read(second.get("id").asLong()).andExpect(status().isOk())))
                .isEqualTo(second);
        assertThat(jdbc.queryForMap("SELECT * FROM valuation_pdf")).isEqualTo(notice);
        // Rouvrir ne rallume ni n'éteint rien : l'agent IA est tel qu'avant la coupure.
        card().andExpect(jsonPath("$.agents[2].enabled").value(true));
        estimate(id, "{}").andExpect(status().isCreated());
    }
}
