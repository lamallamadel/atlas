package com.example.backend.annonce;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.dto.PublicAnnonceResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.geo.PublicLocation;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PublicLocationTest {

    @Test
    void noPointMeansNoLocation() {
        assertThat(PublicLocation.of(1L, null, null, "EXACT")).isNull();
    }

    @Test
    void approximateNeverPublishesThePreciseSpotButStaysWithinTheZone() {
        double lat = 33.573110;
        double lng = -7.589843;
        Map<String, Object> pub = PublicLocation.of(42L, lat, lng, "APPROXIMATE");
        assertThat(pub.get("precision")).isEqualTo("APPROXIMATE");
        assertThat(pub.get("radiusMeters")).isEqualTo(300);
        double dLat = ((Double) pub.get("latitude") - lat) * 111_320;
        double dLng =
                ((Double) pub.get("longitude") - lng) * 111_320 * Math.cos(Math.toRadians(lat));
        // La zone dessinée (300 m) contient toujours le point précis.
        assertThat(Math.hypot(dLat, dLng)).isLessThan(300);
        assertThat(pub.get("latitude")).isNotEqualTo(lat);
        // stable : deux lectures donnent le même point
        assertThat(PublicLocation.of(42L, lat, lng, null)).isEqualTo(pub);
        // Irréversible : tout point de la même case, quelle que soit l'annonce, publie la même
        // position ; il n'y a aucun décalage propre à l'annonce à soustraire.
        assertThat(PublicLocation.of(7L, lat + 0.0004, lng + 0.0004, "APPROXIMATE")).isEqualTo(pub);
    }

    @Test
    void exactPublishesThePointWithoutRadius() {
        Map<String, Object> pub = PublicLocation.of(7L, 33.57311, -7.58984, "EXACT");
        assertThat(pub).containsEntry("precision", "EXACT").doesNotContainKey("radiusMeters");
        assertThat(pub.get("latitude")).isEqualTo(33.57311);
    }

    @Test
    void thePortalResponseCarriesTheApproximatePointNeverThePreciseOne() {
        Annonce a = new Annonce();
        a.setId(9L);
        a.setTitle("Appartement");
        a.setLatitude(33.573110);
        a.setLongitude(-7.589843);
        a.setLocationPrecision("APPROXIMATE");
        Object location = PublicAnnonceResponse.from(a).meta().get("location");
        assertThat(location).isInstanceOf(Map.class);
        String json = location.toString();
        assertThat(json).doesNotContain("33.57311").doesNotContain("-7.589843");
        assertThat(json).contains("radiusMeters=300");

        a.setLatitude(null);
        a.setLongitude(null);
        assertThat(PublicAnnonceResponse.from(a).meta()).doesNotContainKey("location");
    }
}
