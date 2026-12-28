package com.example.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.branding.DomainCertificates;
import com.example.backend.entity.CustomDomainMappingEntity;
import com.example.backend.repository.CustomDomainMappingRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

/** SF-13, EX-MB-005 : ouverture du domaine propre et vérification du TXT. */
class CustomDomainServiceTest {

    private final CustomDomainMappingRepository repo = mock(CustomDomainMappingRepository.class);
    private final DomainCertificates certificates = mock(DomainCertificates.class);

    /** TXT publié ou non, sans réseau. */
    private CustomDomainService service(String target, boolean txt) {
        when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
        return new CustomDomainService(repo, null, certificates, target) {
            @Override
            boolean txtRecordPublished(String domain, String code) {
                return txt;
            }
        };
    }

    @Test
    void withoutTheCnameTargetTheDomainIsNotOpenAndNothingIsWritten() {
        CustomDomainService s = service("  ", true);
        assertThat(s.availability().available()).isFalse();
        assertThat(s.availability().cnameTarget()).isNull();

        assertThatThrownBy(() -> s.addCustomDomain("ORG-A", "immo.port.ma", true))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("CUSTOM_DOMAINS_UNAVAILABLE");
        verify(repo, never()).save(any());
    }

    @Test
    void theTargetComesFromTheSettingNeverFromTheCode() {
        when(certificates.enabled()).thenReturn(true);
        CustomDomainService s = service("domaines.atlas.example", true);
        assertThat(s.availability())
                .isEqualTo(
                        new CustomDomainService.Availability(true, "domaines.atlas.example", true));
        CustomDomainMappingEntity m = s.addCustomDomain("ORG-A", "Immo.Port.MA", true);
        assertThat(m.getCnameTarget()).isEqualTo("domaines.atlas.example");
        assertThat(m.getDomain()).isEqualTo("immo.port.ma");
    }

    @Test
    void aVerifiedDomainIsHandedToTheCertificatesAndAnActiveOneStaysActive() {
        CustomDomainService s = service("domaines.atlas.example", true);
        CustomDomainMappingEntity m = new CustomDomainMappingEntity();
        m.setOrgId("ORG-A");
        m.setDomain("immo.port.ma");
        m.setTxtVerificationCode("atlas-verify-1");
        when(repo.findByDomain("immo.port.ma")).thenReturn(Optional.of(m));

        assertThat(s.verifyDnsConfiguration("ORG-A", "immo.port.ma")).isTrue();
        assertThat(m.getStatus()).isEqualTo("ssl_pending");
        assertThat(m.getDnsConfigured()).isTrue();
        verify(certificates).domainVerified(m);

        m.setStatus("active");
        s.verifyDnsConfiguration("ORG-A", "immo.port.ma");
        assertThat(m.getStatus()).isEqualTo("active");
    }

    @Test
    void aMissingTxtAfterVerificationLeavesTheDomainAsItIs() {
        CustomDomainService s = service("domaines.atlas.example", false);
        CustomDomainMappingEntity m = new CustomDomainMappingEntity();
        m.setOrgId("ORG-A");
        m.setDomain("immo.port.ma");
        m.setDnsConfigured(true);
        m.setStatus("active");
        when(repo.findByDomain("immo.port.ma")).thenReturn(Optional.of(m));

        assertThat(s.verifyDnsConfiguration("ORG-A", "immo.port.ma")).isFalse();
        assertThat(m.getStatus()).isEqualTo("active");
        assertThat(m.getDnsConfigured()).isTrue();
    }

    @Test
    void removingADomainReleasesItsCertificate() {
        CustomDomainService s = service("domaines.atlas.example", true);
        CustomDomainMappingEntity m = new CustomDomainMappingEntity();
        m.setOrgId("ORG-A");
        m.setDomain("immo.port.ma");
        when(repo.findByDomain("immo.port.ma")).thenReturn(Optional.of(m));

        s.removeDomain("ORG-A", "immo.port.ma");
        verify(certificates).domainRemoved(m);
        verify(repo).delete(m);
    }
}
