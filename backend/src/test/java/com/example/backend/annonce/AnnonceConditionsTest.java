package com.example.backend.annonce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.backend.dto.AnnonceConditions;
import com.example.backend.dto.PublicAnnonceResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class AnnonceConditionsTest {

    @Test
    void validatesKnownKeysAndKeepsUnknownOnes() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("petsAllowed", true);
        raw.put("depositMonths", 2.0);
        raw.put("availableFrom", " 2027-02-01 ");
        raw.put("smokingAllowed", null);
        raw.put("visitSchedule", Map.of("a", 1)); // ancien JSON libre
        Map<String, Object> out = AnnonceConditions.validate(raw);
        assertThat(out)
                .containsEntry("petsAllowed", true)
                .containsEntry("depositMonths", 2)
                .containsEntry("availableFrom", "2027-02-01")
                .doesNotContainKey("smokingAllowed")
                .containsKey("visitSchedule");
    }

    @Test
    void refusesWrongTypesAndRanges() {
        assertThatThrownBy(() -> AnnonceConditions.validate(Map.of("petsAllowed", "oui")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("CONDITIONS_INVALID");
        assertThatThrownBy(() -> AnnonceConditions.validate(Map.of("depositMonths", 40)))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> AnnonceConditions.validate(Map.of("minLeaseMonths", 0)))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> AnnonceConditions.validate(Map.of("monthlyCharges", -5)))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> AnnonceConditions.validate(Map.of("availableFrom", "demain")))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void onlyRentalsExposeConditionsOnThePortal() {
        Annonce rent = listing(AnnonceType.RENT);
        Annonce sale = listing(AnnonceType.SALE);
        assertThat(PublicAnnonceResponse.from(rent).meta()).containsKey("conditions");
        assertThat(PublicAnnonceResponse.from(sale).meta()).doesNotContainKey("conditions");
    }

    @Test
    void sentencesCoverOnlyWhatIsStated() {
        Annonce rent = listing(AnnonceType.RENT);
        assertThat(AnnonceConditions.sentences(rent.getType(), rent.getRulesJson()))
                .containsExactly("Animaux acceptés", "Dépôt de garantie : 2 mois");
        assertThat(AnnonceConditions.sentences(AnnonceType.RENT, Map.of())).isEmpty();
    }

    private static Annonce listing(AnnonceType type) {
        Annonce a = new Annonce();
        a.setId(1L);
        a.setTitle("Appartement");
        a.setType(type);
        Map<String, Object> rules = new HashMap<>();
        rules.put("petsAllowed", true);
        rules.put("depositMonths", 2);
        rules.put("junk", List.of(1));
        a.setRulesJson(rules);
        return a;
    }
}
