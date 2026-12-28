package com.example.backend.branding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.backend.entity.CustomDomainMappingEntity;
import com.example.backend.repository.CustomDomainMappingRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * SF-13, EX-MB-005 : un domaine vérifié n'est déclaré « actif » qu'une fois vu en https avec un
 * certificat valide ; le fournisseur est éteint par défaut.
 */
class DomainCertificatesTest {

    private final CustomDomainMappingRepository repo = mock(CustomDomainMappingRepository.class);
    private final CloudflareCustomHostnames cloudflare = mock(CloudflareCustomHostnames.class);
    private final CertificateProbe probe = mock(CertificateProbe.class);

    @BeforeEach
    void saveReturnsTheRow() {
        when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private DomainCertificates with(String provider) {
        return new DomainCertificates(repo, cloudflare, probe, provider);
    }

    private static CustomDomainMappingEntity verified(String status) {
        CustomDomainMappingEntity m = new CustomDomainMappingEntity();
        m.setOrgId("ORG-A");
        m.setDomain("immo.port.ma");
        m.setDnsConfigured(true);
        m.setStatus(status);
        return m;
    }

    @Test
    void offByDefaultNothingIsCalledNorMarked() {
        DomainCertificates off = with(null);
        assertThat(off.provider()).isEqualTo("none");
        assertThat(with("inconnu").enabled()).isFalse();

        CustomDomainMappingEntity m = verified("ssl_pending");
        off.domainVerified(m);
        off.check(m);
        off.checkAll();
        off.domainRemoved(m);

        assertThat(m.getStatus()).isEqualTo("ssl_pending");
        assertThat(m.getSslEnabled()).isNotEqualTo(Boolean.TRUE);
        verifyNoInteractions(cloudflare, probe);
    }

    @Test
    void cloudflareDeclaresTheVerifiedDomainThenTheCertificateIsSeen() {
        DomainCertificates c = with(" Cloudflare ");
        when(cloudflare.register("immo.port.ma")).thenReturn("ch-1");
        CustomDomainMappingEntity m = verified("ssl_pending");

        c.domainVerified(m);
        assertThat(m.getSslCertificateArn()).isEqualTo("ch-1");
        assertThat(m.getSslProvider()).isEqualTo("cloudflare");

        // Pas encore en https : reste en attente, la déclaration n'est pas refaite.
        when(probe.validUntil("immo.port.ma")).thenReturn(Optional.empty());
        c.check(m);
        assertThat(m.getStatus()).isEqualTo("ssl_pending");
        assertThat(m.getSslEnabled()).isFalse();

        LocalDateTime until = LocalDateTime.now().plusDays(89);
        when(probe.validUntil("immo.port.ma")).thenReturn(Optional.of(until));
        c.check(m);
        assertThat(m.getStatus()).isEqualTo("active");
        assertThat(m.getSslEnabled()).isTrue();
        assertThat(m.getSslExpiresAt()).isEqualTo(until);
        assertThat(m.getSslIssuedAt()).isNotNull();
        verify(cloudflare).register("immo.port.ma");

        c.domainRemoved(m);
        verify(cloudflare).unregister("ch-1");
    }

    @Test
    void aFailedDeclarationIsRetriedAtTheNextPass() {
        DomainCertificates c = with("cloudflare");
        when(cloudflare.register("immo.port.ma"))
                .thenThrow(new IllegalStateException("Cloudflare a répondu 500"))
                .thenReturn("ch-2");
        when(probe.validUntil(any())).thenReturn(Optional.empty());
        CustomDomainMappingEntity m = verified("ssl_pending");

        c.domainVerified(m);
        assertThat(m.getSslCertificateArn()).isNull();
        when(repo.findByDnsConfiguredTrue()).thenReturn(List.of(m));
        c.checkAll();
        assertThat(m.getSslCertificateArn()).isEqualTo("ch-2");
    }

    @Test
    void onDemandOnlyWatchesTheDomainAndAnExpiredOrLostCertificateGoesBackToPending() {
        DomainCertificates c = with("on-demand");
        CustomDomainMappingEntity m = verified("active");
        m.setSslEnabled(true);
        m.setLastVerificationAttempt(LocalDateTime.now().minusDays(2));
        when(repo.findByDnsConfiguredTrue()).thenReturn(List.of(m));
        when(probe.validUntil("immo.port.ma"))
                .thenReturn(Optional.of(LocalDateTime.now().minusMinutes(1)));

        c.checkAll();
        assertThat(m.getStatus()).isEqualTo("ssl_pending");
        assertThat(m.getSslEnabled()).isFalse();
        verifyNoInteractions(cloudflare);
    }

    @Test
    void anActiveDomainIsCheckedOnlyOnceADay() {
        DomainCertificates c = with("on-demand");
        CustomDomainMappingEntity m = verified("active");
        m.setLastVerificationAttempt(LocalDateTime.now().minusHours(2));
        when(repo.findByDnsConfiguredTrue()).thenReturn(List.of(m));

        c.checkAll();
        verify(probe, never()).validUntil(any());
        assertThat(m.getStatus()).isEqualTo("active");
    }
}
