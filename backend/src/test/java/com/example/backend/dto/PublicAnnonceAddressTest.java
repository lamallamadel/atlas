package com.example.backend.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.entity.Annonce;
import org.junit.jupiter.api.Test;

/** L'adresse saisie par l'agence ne sort sur le portail qu'avec « position exacte ». */
class PublicAnnonceAddressTest {

    private static Annonce agencyListing(String district, String precision) {
        Annonce a = new Annonce();
        a.setAddress("12 rue de Fès");
        a.setDistrict(district);
        a.setLocationPrecision(precision);
        return a;
    }

    private static String shown(Annonce a) {
        return PublicAnnonceResponse.from(a).address();
    }

    @Test
    void theStreetStaysInTheAgency_unlessTheExactPositionIsPublished() {
        assertThat(shown(agencyListing("Malabata", "APPROXIMATE"))).isEqualTo("Malabata");
        assertThat(shown(agencyListing("Malabata", null))).isEqualTo("Malabata");
        assertThat(shown(agencyListing(" ", null))).isNull();
        assertThat(shown(agencyListing(null, "APPROXIMATE"))).isNull();
        assertThat(shown(agencyListing("Malabata", "EXACT"))).isEqualTo("12 rue de Fès");
    }

    @Test
    void anOwnersListingAlreadyCarriesItsDistrict() {
        Annonce a = agencyListing(null, null);
        a.setAddress("Malabata");
        a.setPublisherKind("OWNER");
        assertThat(shown(a)).isEqualTo("Malabata");
    }
}
