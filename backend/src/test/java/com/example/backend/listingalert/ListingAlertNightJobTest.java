package com.example.backend.listingalert;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.repository.AnnonceRepository;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tournée du contrôle de nuit (SF-33, EX-AGT-101) : une fois par agence qui a une annonce publiée
 * ou une alerte ouverte ; une agence en échec n'arrête pas les suivantes.
 */
class ListingAlertNightJobTest {

    private static Annonce publishedIn(String orgId) {
        Annonce a = new Annonce();
        a.setOrgId(orgId);
        a.setStatus(AnnonceStatus.PUBLISHED);
        return a;
    }

    @Test
    void eachAgencyIsVisitedOnceAndAFailureDoesNotStopTheOthers() {
        AnnonceRepository annonces = mock(AnnonceRepository.class);
        ListingAlertRepository alerts = mock(ListingAlertRepository.class);
        ListingAlertChecker checker = mock(ListingAlertChecker.class);
        when(annonces.findByStatus(AnnonceStatus.PUBLISHED))
                .thenReturn(
                        List.of(publishedIn("ORG-1"), publishedIn("ORG-1"), publishedIn("ORG-2")));
        // ORG-3 n'a plus d'annonce publiée, mais une alerte reste ouverte : elle doit se clore.
        when(alerts.findOrgIdsByStatus(ListingAlertStatus.OPEN))
                .thenReturn(List.of("ORG-2", "ORG-3"));
        doThrow(new IllegalStateException("base indisponible"))
                .when(checker)
                .night(eq("ORG-1"), any());

        new ListingAlertNightJob(annonces, alerts, checker).run();

        verify(checker, times(1)).night(eq("ORG-1"), any());
        verify(checker, times(1)).night(eq("ORG-2"), any());
        verify(checker, times(1)).night(eq("ORG-3"), any());
        verifyNoMoreInteractions(checker);
    }
}
