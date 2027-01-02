package com.example.backend.agents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.backend.brain.BrainClientService;
import com.example.backend.entity.Annonce;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.util.TenantContext;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Texte proposé pour un portail : aucun chiffre que l'annonce ne porte pas (SF-33, lot 8). */
class ListingCopyControllerTest {

    private final AgentsService agents = mock(AgentsService.class);
    private final AnnonceRepository listings = mock(AnnonceRepository.class);
    private final BrainClientService brain = mock(BrainClientService.class);
    private final ListingCopyController api = new ListingCopyController(agents, listings, brain);

    @BeforeEach
    void listing() {
        TenantContext.setOrgId("ORG-COPY");
        Annonce a = new Annonce();
        a.setOrgId("ORG-COPY");
        a.setPrice(new BigDecimal("1250000.00"));
        a.setSurface(70.0);
        a.setRooms(3);
        a.setBedrooms(2);
        when(listings.findById(1L)).thenReturn(Optional.of(a));
        when(agents.aiAllowed("ORG-COPY", AgentKey.SYNDICATION)).thenReturn(true);
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private ListingCopyController.Proposal suggest(String written) {
        when(brain.agentText(any(), anyMap())).thenReturn(Optional.of(written));
        String language = written.matches("(?s).*\\p{IsArabic}.*") ? "ar" : "fr";
        return api.suggest(1L, new ListingCopyController.Request("AVITO", language));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Appartement 3 pièces\nSurface de 70 m2, 2 chambres, 1 250 000 MAD.",
                "Appartement 70 m²\n3 pièces. Prix : 1.250.000 DH, soit 1,25 million.",
                "شقة ٧٠ م²\n٣ غرف بسعر ١٢٥٠٠٠٠ درهم",
                "Appartement lumineux\nDeux chambres, à visiter."
            })
    void figuresOfTheListingAreKept(String written) {
        assertThat(suggest(written).title()).isNotBlank();
    }

    @Test
    void aTextInTheWrongLanguageIsRefused() {
        when(brain.agentText(any(), anyMap())).thenReturn(Optional.of("شقة\nغرفتان"));
        assertThatThrownBy(() -> api.suggest(1L, new ListingCopyController.Request("AVITO", "fr")))
                .hasMessageContaining("COPY_REFUSED");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Appartement 3 pièces\nPrix : 1 200 000 MAD.",
                "Appartement 3 pièces\nPrix : 1 253 000 MAD.",
                "Appartement 90 m²\nDeux chambres.",
                "Appartement\n2 chambres à 5 minutes du tramway.",
                "شقة ٩٠ م²\nغرفتان",
                "Appartement\nÀ saisir pour un million.",
                "Appartement\nAppelez le 0612345678."
            })
    void anInventedFigureRefusesTheText(String written) {
        assertThatThrownBy(() -> suggest(written))
                .hasMessageContaining("422")
                .hasMessageContaining("COPY_NUMBERS");
    }
}
