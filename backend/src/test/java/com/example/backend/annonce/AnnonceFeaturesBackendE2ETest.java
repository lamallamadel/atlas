package com.example.backend.annonce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.geo.NominatimClient;
import com.example.backend.repository.OrganizationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/** Lot 1 du module annonces : caractéristiques et équipements déclarés d'un bien. */
@BackendE2ETest
class AnnonceFeaturesBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "annonce-carac";

    @Autowired private OrganizationRepository organizations;
    @Autowired private NominatimClient nominatim;

    @BeforeEach
    void setUp() {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(ORG);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Agence Caractéristiques");
        o.setVerified(true);
        organizations.save(o);
    }

    private JsonNode call(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b,
            int expected)
            throws Exception {
        return objectMapper.readTree(
                mockMvc.perform(b.header(TENANT_HEADER, ORG).with(jwtAs(ORG, "u-agent", "ADMIN")))
                        .andExpect(status().is(expected))
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    private static String body(String extra) {
        return "{\"title\":\"Appartement 3 pièces\",\"type\":\"SALE\",\"category\":\"APARTMENT\","
                + "\"city\":\"Casablanca\",\"surface\":88,\"price\":1200000,\"currency\":\"MAD\""
                + extra
                + "}";
    }

    @Test
    void featuresAreStoredReturnedAndUpdated() throws Exception {
        JsonNode created =
                call(
                        post("/api/v1/annonces")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        body(
                                                ",\"rooms\":3,\"bedrooms\":2,\"bathrooms\":1,\"floor\":4,"
                                                        + "\"totalFloors\":6,\"yearBuilt\":2015,\"furnished\":false,"
                                                        + "\"propertyCondition\":\"bon_etat\","
                                                        + "\"features\":[\"ascenseur\",\"balcon\",\"ascenseur\"]")),
                        201);
        long id = created.get("id").asLong();
        assertThat(created.get("rooms").asInt()).isEqualTo(3);
        assertThat(created.get("furnished").asBoolean()).isFalse();
        assertThat(created.get("propertyCondition").asText()).isEqualTo("bon_etat");
        assertThat(created.get("features")).hasSize(2); // doublon écarté

        JsonNode updated =
                call(
                        put("/api/v1/annonces/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"rooms\":4,\"features\":[\"piscine\"]}"),
                        200);
        assertThat(updated.get("rooms").asInt()).isEqualTo(4);
        assertThat(updated.get("bedrooms").asInt()).isEqualTo(2); // inchangé
        assertThat(updated.get("features").get(0).asText()).isEqualTo("piscine");
    }

    @Test
    void anUnknownFeatureOrConditionIsRefused() throws Exception {
        call(
                post("/api/v1/annonces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(",\"features\":[\"jacuzzi_volant\"]")),
                400);
        call(
                post("/api/v1/annonces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(",\"propertyCondition\":\"parfait\"")),
                400);
        call(
                post("/api/v1/annonces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(",\"rooms\":-1")),
                400);
    }

    @Test
    void unfilledFeaturesStayAbsentOnThePortal() throws Exception {
        JsonNode created =
                call(
                        post("/api/v1/annonces")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("")),
                        201);
        long id = created.get("id").asLong();
        assertThat(created.get("rooms").isNull()).isTrue();
        assertThat(created.get("features").isNull()).isTrue();
        // brouillon : pas sur le portail ; on vérifie seulement que la fiche pro ne fabrique rien
        JsonNode read = call(get("/api/v1/annonces/" + id), 200);
        assertThat(read.get("furnished").isNull()).isTrue();
    }

    @Test
    void listFiltersByCategoryAndMinimumRoomsAndSeasonalTypeIsAccepted() throws Exception {
        call(
                post("/api/v1/annonces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(",\"rooms\":2")),
                201);
        call(
                post("/api/v1/annonces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"title\":\"Villa avec piscine\",\"type\":\"SEASONAL\","
                                        + "\"category\":\"VILLA\",\"city\":\"Agadir\",\"rooms\":6}"),
                201);

        JsonNode villas = call(get("/api/v1/annonces").param("category", "villa"), 200);
        assertThat(villas.get("content")).hasSize(1);
        assertThat(villas.get("content").get(0).get("type").asText()).isEqualTo("SEASONAL");

        JsonNode big = call(get("/api/v1/annonces").param("roomsMin", "5"), 200);
        assertThat(big.get("content")).hasSize(1);
        JsonNode all = call(get("/api/v1/annonces").param("roomsMin", "2"), 200);
        assertThat(all.get("content")).hasSize(2);
    }

    @Test
    void videoAndVirtualTourLinksAreCheckedStoredAndCanBeCleared() throws Exception {
        JsonNode created =
                call(
                        post("/api/v1/annonces")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        body(
                                                ",\"videoUrl\":\"https://www.youtube.com/watch?v=abc123\","
                                                        + "\"virtualTourUrl\":\"https://my.matterport.com/show/?m=xyz\"")),
                        201);
        long id = created.get("id").asLong();
        assertThat(created.get("videoUrl").asText()).contains("youtube.com");
        assertThat(created.get("virtualTourUrl").asText()).contains("matterport.com");

        // Hôte hors liste, http, ou visite 3D donnée comme vidéo : refusé.
        for (String bad :
                new String[] {
                    "\"videoUrl\":\"https://evil.example.com/v.mp4\"",
                    "\"videoUrl\":\"http://www.youtube.com/watch?v=abc\"",
                    "\"videoUrl\":\"https://my.matterport.com/show/?m=xyz\"",
                    "\"virtualTourUrl\":\"https://evil.example.com/tour\""
                }) {
            JsonNode err =
                    call(
                            post("/api/v1/annonces")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body("," + bad)),
                            400);
            assertThat(err.toString()).contains("VIRTUAL_TOUR_REFUSED");
        }

        // Absent = inchangé ; vide = effacé.
        JsonNode kept =
                call(
                        put("/api/v1/annonces/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"Nouveau titre\"}"),
                        200);
        assertThat(kept.get("videoUrl").asText()).contains("youtube.com");
        JsonNode cleared =
                call(
                        put("/api/v1/annonces/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"videoUrl\":\"\",\"virtualTourUrl\":\"\"}"),
                        200);
        assertThat(cleared.hasNonNull("videoUrl")).isFalse();
        assertThat(cleared.hasNonNull("virtualTourUrl")).isFalse();
    }

    @Test
    void rentalConditionsAreStoredAndAWrongValueIsRefused() throws Exception {
        JsonNode created =
                call(
                        post("/api/v1/annonces")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"title\":\"Appartement à louer\",\"type\":\"RENT\","
                                                + "\"rulesJson\":{\"petsAllowed\":false,"
                                                + "\"depositMonths\":2,\"availableFrom\":\"2027-03-01\"}}"),
                        201);
        assertThat(created.get("rulesJson").get("petsAllowed").asBoolean()).isFalse();
        assertThat(created.get("rulesJson").get("availableFrom").asText()).isEqualTo("2027-03-01");
        call(
                post("/api/v1/annonces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"title\":\"Appartement à louer\",\"type\":\"RENT\","
                                        + "\"rulesJson\":{\"depositMonths\":\"deux\"}}"),
                400);
    }

    @Test
    void locationIsStoredTogetherAndCanBeCleared() throws Exception {
        JsonNode created =
                call(
                        post("/api/v1/annonces")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        body(
                                                ",\"latitude\":33.5731,\"longitude\":-7.5898,\"district\":\"Maârif\"")),
                        201);
        long id = created.get("id").asLong();
        assertThat(created.get("latitude").asDouble()).isEqualTo(33.5731);
        assertThat(created.get("locationPrecision").asText()).isEqualTo("APPROXIMATE");
        assertThat(created.get("district").asText()).isEqualTo("Maârif");

        call(
                post("/api/v1/annonces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(",\"latitude\":33.5")),
                400);
        call(
                post("/api/v1/annonces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(",\"latitude\":133.5,\"longitude\":1")),
                400);

        JsonNode exact =
                call(
                        put("/api/v1/annonces/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"locationPrecision\":\"EXACT\"}"),
                        200);
        assertThat(exact.get("locationPrecision").asText()).isEqualTo("EXACT");
        assertThat(exact.get("latitude").asDouble()).isEqualTo(33.5731);

        JsonNode cleared =
                call(
                        put("/api/v1/annonces/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"clearLocation\":true}"),
                        200);
        assertThat(cleared.get("latitude").isNull()).isTrue();
        assertThat(cleared.get("locationPrecision").isNull()).isTrue();
    }

    @Test
    void geocodeReturnsCandidatesFromTheMapServiceAndNeverInventsOne() throws Exception {
        HttpServer fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext(
                "/",
                ex -> {
                    byte[] out =
                            ("[{\"lat\":\"33.5731\",\"lon\":\"-7.5898\","
                                            + "\"display_name\":\"Maârif, Casablanca, Maroc\","
                                            + "\"address\":{\"suburb\":\"Maârif\",\"city\":\"Casablanca\"}}]")
                                    .getBytes(StandardCharsets.UTF_8);
                    ex.getResponseHeaders().add("Content-Type", "application/json");
                    ex.sendResponseHeaders(200, out.length);
                    ex.getResponseBody().write(out);
                    ex.close();
                });
        fake.start();
        try {
            nominatim.setBaseUrl("http://127.0.0.1:" + fake.getAddress().getPort());
            JsonNode found =
                    call(
                            post("/api/v1/annonces/geocode")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"address\":\"Maârif\",\"city\":\"Casablanca\"}"),
                            200);
            assertThat(found).hasSize(1);
            assertThat(found.get(0).get("district").asText()).isEqualTo("Maârif");
            assertThat(found.get(0).get("latitude").asDouble()).isEqualTo(33.5731);
        } finally {
            fake.stop(0);
        }
        call(
                post("/api/v1/annonces/geocode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"),
                400);
        nominatim.setBaseUrl("http://127.0.0.1:9");
        call(
                post("/api/v1/annonces/geocode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"city\":\"Rabat\"}"),
                503);
    }
}
