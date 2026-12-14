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
    @Autowired private com.example.backend.repository.AnnonceRepository annonces;
    @Autowired private javax.sql.DataSource dataSource;
    @Autowired private jakarta.persistence.EntityManager entityManager;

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
                    "\"videoUrl\":\"https://www.youtube.com/@agence\"",
                    "\"videoUrl\":\"https://vimeo.com/showcase/1\"",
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

    private long publishedIn(String city, String extra) throws Exception {
        JsonNode created =
                call(
                        post("/api/v1/annonces")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"title\":\"Bien "
                                                + city
                                                + " "
                                                + System.nanoTime()
                                                + "\",\"type\":\"SALE\",\"category\":\"VILLA\","
                                                + "\"city\":\""
                                                + city
                                                + "\",\"price\":1000000"
                                                + extra
                                                + "}"),
                        201);
        long id = created.get("id").asLong();
        var a = annonces.findById(id).orElseThrow();
        a.setStatus(com.example.backend.entity.enums.AnnonceStatus.PUBLISHED);
        annonces.saveAndFlush(a);
        return id;
    }

    private JsonNode portal(String city, String... params) throws Exception {
        var req = get("/api/v1/portal/annonces").param("city", city);
        for (int i = 0; i < params.length; i += 2) {
            req = req.param(params[i], params[i + 1]);
        }
        return objectMapper.readTree(
                mockMvc.perform(req)
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    @Test
    void portalFiltersByEveryRequestedFeatureAndIgnoresUnknownCodes() throws Exception {
        String city = "Zagora-eq";
        long both = publishedIn(city, ",\"features\":[\"piscine\",\"jardin\"]");
        publishedIn(city, ",\"features\":[\"piscine\"]");
        publishedIn(city, "");

        assertThat(portal(city).get("content")).hasSize(3);
        assertThat(portal(city, "features", "piscine").get("content")).hasSize(2);
        JsonNode two = portal(city, "features", "piscine,jardin").get("content");
        assertThat(two).hasSize(1);
        assertThat(two.get(0).get("id").asLong()).isEqualTo(both);
        // Un code inconnu ne filtre rien (et n'ouvre aucune porte vers le LIKE).
        assertThat(portal(city, "features", "%,x").get("content")).hasSize(3);

        // Retirer un équipement met l'index à jour.
        call(
                put("/api/v1/annonces/" + both)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"features\":[\"jardin\"]}"),
                200);
        assertThat(portal(city, "features", "piscine").get("content")).hasSize(1);
    }

    @Test
    void mapZoneIsRoundedOutwardSoThePreciseSpotCannotBeProbed() throws Exception {
        String city = "Zagora-geo";
        // Point à 33.57314 / -7.58986, annonce « zone approximative » : le portail ne publie que
        // ça.
        publishedIn(city, ",\"latitude\":33.57314,\"longitude\":-7.58986");
        publishedIn(city, "");

        // Zone qui contient le point.
        assertThat(
                        portal(
                                        city, "minLat", "33.5", "minLng", "-7.7", "maxLat", "33.6",
                                        "maxLng", "-7.5")
                                .get("content"))
                .hasSize(1);
        // Zone qui s'arrête juste avant (33.5731 < 33.57314) mais dans la même case publiée
        // [33.573 ; 33.576] : arrondie vers l'extérieur, elle contient quand même l'annonce.
        assertThat(
                        portal(
                                        city, "minLat", "33.50", "minLng", "-7.7", "maxLat",
                                        "33.5731", "maxLng", "-7.5")
                                .get("content"))
                .hasSize(1);
        // Zone nettement ailleurs : rien. Une annonce sans point n'est jamais dans une zone.
        assertThat(
                        portal(
                                        city, "minLat", "34.0", "minLng", "-7.7", "maxLat", "34.2",
                                        "maxLng", "-7.5")
                                .get("content"))
                .isEmpty();
        // Zone incomplète, inversée ou trop large : 400.
        for (String[] bad :
                new String[][] {
                    {"minLat", "33.5", "maxLat", "33.6"},
                    {"minLat", "33.6", "minLng", "-7.7", "maxLat", "33.5", "maxLng", "-7.5"},
                    {"minLat", "10", "minLng", "-20", "maxLat", "40", "maxLng", "10"}
                }) {
            var req = get("/api/v1/portal/annonces").param("city", city);
            for (int i = 0; i < bad.length; i += 2) {
                req = req.param(bad[i], bad[i + 1]);
            }
            mockMvc.perform(req).andExpect(status().isBadRequest());
        }
    }

    @Test
    void listFiltersByPriceRangeAndV2ExposesTheDeclaredFields() throws Exception {
        call(
                post("/api/v1/annonces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                body(
                                        ",\"rooms\":3,\"features\":[\"parking\"],\"videoUrl\":\"https://youtu.be/abc12345\"")),
                201);
        call(
                post("/api/v1/annonces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"title\":\"Petit prix\",\"type\":\"SALE\",\"price\":300000,\"currency\":\"MAD\"}"),
                201);
        assertThat(call(get("/api/v1/annonces").param("priceMin", "500000"), 200).get("content"))
                .hasSize(1);
        assertThat(call(get("/api/v1/annonces").param("priceMax", "500000"), 200).get("content"))
                .hasSize(1);
        assertThat(
                        call(
                                        get("/api/v1/annonces")
                                                .param("priceMin", "300000")
                                                .param("priceMax", "1200000"),
                                        200)
                                .get("content"))
                .hasSize(2);

        JsonNode v2 =
                call(get("/api/v2/annonces").param("q", "Appartement"), 200).get("content").get(0);
        assertThat(v2.get("details").get("rooms").asInt()).isEqualTo(3);
        assertThat(v2.get("details").get("features").get(0).asText()).isEqualTo("parking");
        assertThat(v2.get("videoUrl").asText()).contains("youtu.be");
    }

    @Test
    void anEditCanClearCharacteristicsAndAnUnknownFieldIsRefused() throws Exception {
        long id =
                call(
                                post("/api/v1/annonces")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                body(
                                                        ",\"rooms\":4,\"furnished\":true,"
                                                                + "\"propertyCondition\":\"neuf\",\"district\":\"Maârif\"")),
                                201)
                        .get("id")
                        .asLong();
        JsonNode cleared =
                call(
                        put("/api/v1/annonces/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"clearFields\":[\"rooms\",\"furnished\",\"propertyCondition\"],"
                                                + "\"district\":\"\"}"),
                        200);
        assertThat(cleared.hasNonNull("rooms")).isFalse();
        assertThat(cleared.hasNonNull("furnished")).isFalse();
        assertThat(cleared.hasNonNull("propertyCondition")).isFalse();
        assertThat(cleared.hasNonNull("district")).isFalse();
        call(
                put("/api/v1/annonces/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clearFields\":[\"price\"]}"),
                400);
    }

    @Test
    void categoryFilterMatchesTheCodeAndTheFrenchLabelOfOlderListings() throws Exception {
        call(
                post("/api/v1/annonces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"title\":\"Ancienne annonce\",\"type\":\"SALE\","
                                        + "\"category\":\"Appartement\"}"),
                201);
        call(
                post("/api/v1/annonces").contentType(MediaType.APPLICATION_JSON).content(body("")),
                201);
        assertThat(call(get("/api/v1/annonces").param("category", "APARTMENT"), 200).get("content"))
                .hasSize(2);
        assertThat(call(get("/api/v1/annonces").param("category", "VILLA"), 200).get("content"))
                .isEmpty();
    }

    @Test
    void featuresIndexIsCaughtUpForListingsSavedBeforeTheColumn() throws Exception {
        String city = "Zagora-rattrapage";
        long id = publishedIn(city, ",\"features\":[\"piscine\"]");
        // Même connexion que la transaction du test, sinon la ligne n'est pas visible.
        entityManager.flush();
        java.sql.Connection c =
                org.springframework.jdbc.datasource.DataSourceUtils.getConnection(dataSource);
        try (var ps = c.prepareStatement("UPDATE annonce SET features_index = NULL WHERE id = ?")) {
            ps.setLong(1, id);
            assertThat(ps.executeUpdate()).isEqualTo(1);
        }
        entityManager.clear();
        assertThat(portal(city, "features", "piscine").get("content")).isEmpty();
        assertThat(com.example.backend.service.AnnonceFeaturesIndex.fill(c))
                .isGreaterThanOrEqualTo(1);
        entityManager.clear();
        assertThat(portal(city, "features", "piscine").get("content")).hasSize(1);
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
