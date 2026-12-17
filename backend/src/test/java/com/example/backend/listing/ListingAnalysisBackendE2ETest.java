package com.example.backend.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.brain.BrainClientService;
import com.example.backend.brain.dto.FraudResponse;
import com.example.backend.repository.AnnonceRepository;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Analyses lancées à l'enregistrement, avec de vraies validations en base : elles trouvent
 * l'annonce et leur résultat est enregistré.
 */
@BackendE2ETest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ListingAnalysisBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "org-analyse";

    @Autowired private AnnonceRepository annonces;
    @MockitoBean private BrainClientService brain;
    private Long id;

    @AfterEach
    void nettoyer() {
        if (id != null) {
            annonces.deleteById(id);
        }
    }

    private JsonNode call(MockHttpServletRequestBuilder request) throws Exception {
        return objectMapper.readTree(
                mockMvc.perform(
                                request.header(TENANT_HEADER, ORG)
                                        .with(asUser(ORG, "agent-1", "AGENT"))
                                        .contentType(MediaType.APPLICATION_JSON))
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    @Test
    void leRisqueDeFraudeEstCalculeApresLEnregistrementEtVisibleSurLaFiche() throws Exception {
        FraudResponse fraud = new FraudResponse();
        fraud.setScoreFraude(60);
        fraud.setStatut("FRAUDULEUX");
        fraud.setAlertes(List.of("Prix au m² très bas"));
        when(brain.analyzeFraud(any())).thenReturn(Optional.of(fraud));

        id =
                call(post("/api/v1/annonces")
                                .content(
                                        "{\"title\":\"Riad à rénover\",\"type\":\"SALE\",\"city\":\"Tanger\",\"price\":300000,\"surface\":180}"))
                        .get("id")
                        .asLong();
        JsonNode sheet = null;
        for (int i = 0; i < 50 && (sheet == null || !sheet.get("toCheck").asBoolean()); i++) {
            Thread.sleep(100);
            sheet = call(get("/api/v1/annonces/" + id));
        }
        assertThat(sheet.get("toCheck").asBoolean()).isTrue();
        assertThat(sheet.get("fraudScore").asInt()).isEqualTo(60);
        assertThat(call(get("/api/v1/annonces?toCheck=true")).get("totalElements").asInt())
                .isEqualTo(1);
    }
}
