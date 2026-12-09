package com.example.backend.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.entity.enums.DossierStatus;
import org.junit.jupiter.api.Test;

/**
 * Un dossier créé publie un changement de statut sans statut de départ : le test « fermé ? » ne
 * doit pas lever d'exception (Set.of refuse null), sinon l'écouteur journalise une fausse erreur.
 */
class DossierOutcomeClosedTest {

    @Test
    void noStatus_isNotClosed() {
        assertThat(DossierOutcomeService.closed(null)).isFalse();
        assertThat(DossierOutcomeService.closed(DossierStatus.NEW)).isFalse();
        assertThat(DossierOutcomeService.closed(DossierStatus.WON)).isTrue();
        assertThat(DossierOutcomeService.closed(DossierStatus.LOST)).isTrue();
    }
}
