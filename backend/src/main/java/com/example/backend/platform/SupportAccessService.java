package com.example.backend.platform;

import com.example.backend.util.CurrentUser;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Accès support (EX-PLT-010) : une personne, une agence, un motif, 60 minutes, lecture seule.
 * {@link SupportAccessGuard} l'applique à chaque requête.
 */
@Service
public class SupportAccessService {

    static final Duration DURATION = Duration.ofMinutes(60);

    public record View(
            String orgId,
            String agencyName,
            LocalDateTime openedAt,
            LocalDateTime expiresAt,
            long remainingSeconds) {}

    private final SupportAccessRepository accesses;
    private final PlatformAgencyService agencies;

    SupportAccessService(SupportAccessRepository accesses, PlatformAgencyService agencies) {
        this.accesses = accesses;
        this.agencies = agencies;
    }

    /** Ouvre l'accès et ferme celui que la même personne avait encore. */
    @Transactional
    public View open(String orgId, String reason) {
        String motive = PlatformErrors.requireReason(reason);
        agencies.agency(orgId == null ? "" : orgId);
        LocalDateTime now = LocalDateTime.now();
        accesses.open(actor(), now).forEach(a -> a.close(now));
        return view(
                accesses.save(
                        new SupportAccessEntity(actor(), orgId, motive, now, now.plus(DURATION))));
    }

    @Transactional(readOnly = true)
    public Optional<View> current() {
        return accesses.open(actor(), LocalDateTime.now()).stream().findFirst().map(this::view);
    }

    @Transactional
    public View close() {
        LocalDateTime now = LocalDateTime.now();
        SupportAccessEntity access =
                accesses.open(actor(), now).stream()
                        .findFirst()
                        .orElseThrow(
                                () ->
                                        PlatformErrors.conflict(
                                                "NO_SUPPORT_ACCESS: aucun accès support n'est"
                                                        + " ouvert."));
        access.close(now);
        return view(access);
    }

    @Transactional(readOnly = true)
    public boolean isOpen(String orgId) {
        return accesses.open(actor(), LocalDateTime.now()).stream()
                .anyMatch(a -> a.getOrgId().equals(orgId));
    }

    private View view(SupportAccessEntity a) {
        return new View(
                a.getOrgId(),
                agencies.agency(a.getOrgId()).getDisplayName(),
                a.getOpenedAt(),
                a.getExpiresAt(),
                Math.max(0, Duration.between(LocalDateTime.now(), a.getExpiresAt()).toSeconds()));
    }

    private static String actor() {
        return CurrentUser.id()
                .orElseThrow(() -> PlatformErrors.bad("ACTOR_REQUIRED: compte sans identifiant."));
    }
}
