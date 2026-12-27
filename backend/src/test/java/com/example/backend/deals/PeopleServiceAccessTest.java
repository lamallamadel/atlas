package com.example.backend.deals;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.entity.ClientAuthToken;
import com.example.backend.entity.PropertyEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Accès à l'espace client et libellé du bien, sur la page Clients et comptes. */
class PeopleServiceAccessTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 27, 12, 0);

    private static ClientAuthToken token(LocalDateTime expiresAt, LocalDateTime revokedAt) {
        ClientAuthToken t = new ClientAuthToken();
        t.setExpiresAt(expiresAt);
        t.setRevokedAt(revokedAt);
        return t;
    }

    @Test
    void access_isNoneActiveOrExpired() {
        assertThat(PeopleService.access(List.of(), NOW).state()).isEqualTo("NONE");
        assertThat(
                        PeopleService.access(
                                        List.of(
                                                token(NOW.minusDays(1), null),
                                                token(NOW.plusDays(3), NOW.minusHours(1))),
                                        NOW)
                                .state())
                .isEqualTo("EXPIRED");
        PeopleService.ClientSpaceAccess active =
                PeopleService.access(
                        List.of(token(NOW.plusDays(2), null), token(NOW.plusDays(5), null)), NOW);
        assertThat(active.state()).isEqualTo("ACTIVE");
        assertThat(active.until()).isEqualTo(NOW.plusDays(5));
    }

    @Test
    void propertyLabel_isTheTitleOrThePlace() {
        PropertyEntity p = new PropertyEntity();
        p.setTitle("  F4 Maârif ");
        assertThat(PeopleService.propertyLabel(p)).isEqualTo("F4 Maârif");
        p.setTitle(" ");
        p.setDistrict("Racine");
        p.setCity("Casablanca");
        assertThat(PeopleService.propertyLabel(p)).isEqualTo("Racine, Casablanca");
    }
}
