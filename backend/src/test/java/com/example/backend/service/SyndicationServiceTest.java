package com.example.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.repository.AnnonceRepository;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SyndicationServiceTest {

    @Mock private AnnonceRepository annonceRepository;

    @InjectMocks private SyndicationService syndicationService;

    private Annonce activeAnnonce;

    @BeforeEach
    void setUp() {
        activeAnnonce = new Annonce();
        activeAnnonce.setId(1L);
        activeAnnonce.setTitle("Test Title & Co");
        activeAnnonce.setDescription("A beautiful <house>");
        activeAnnonce.setPrice(new BigDecimal("100000"));
        activeAnnonce.setCity("Casablanca");
        activeAnnonce.setAddress("Street 1");
        activeAnnonce.setPhotos(Arrays.asList("url1.jpg", "url2.jpg"));
        activeAnnonce.setStatus(AnnonceStatus.PUBLISHED);
    }

    @Test
    void testGenerateMubawabFeed() {
        when(annonceRepository.findByStatusAndOrgId(AnnonceStatus.PUBLISHED, "org1"))
                .thenReturn(Arrays.asList(activeAnnonce));

        String xml = syndicationService.generateMubawabFeed("org1");

        assertThat(xml).contains("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        assertThat(xml).contains("<properties>");
        assertThat(xml).contains("<reference>1</reference>");
        assertThat(xml).contains("<title>Test Title &amp; Co</title>"); // check escaping
        assertThat(xml)
                .contains("<description><![CDATA[A beautiful <house>]]></description>"); // check
        // CDATA
        assertThat(xml).contains("<price>100000</price>");
        assertThat(xml).contains("<city>Casablanca</city>");
        assertThat(xml).contains("<picture>url1.jpg</picture>");
        assertThat(xml).contains("</properties>");
    }

    @Test
    void theStreetLeavesTheAgencyOnlyWithTheExactPosition() {
        when(annonceRepository.findByStatusAndOrgId(AnnonceStatus.PUBLISHED, "org1"))
                .thenReturn(Arrays.asList(activeAnnonce));
        assertThat(syndicationService.generateMubawabFeed("org1"))
                .contains("<address></address>")
                .doesNotContain("Street 1");

        activeAnnonce.setDistrict("Maârif");
        assertThat(syndicationService.generateMubawabFeed("org1"))
                .contains("<address>Maârif</address>");

        activeAnnonce.setLocationPrecision("EXACT");
        assertThat(syndicationService.generateMubawabFeed("org1"))
                .contains("<address>Street 1</address>");
        assertThat(syndicationService.generateAvitoFeed("org1")).doesNotContain("Street 1");
    }

    @Test
    void testGenerateAvitoFeed() {
        when(annonceRepository.findByStatusAndOrgId(AnnonceStatus.PUBLISHED, "org1"))
                .thenReturn(Arrays.asList(activeAnnonce));

        String xml = syndicationService.generateAvitoFeed("org1");

        assertThat(xml).contains("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        assertThat(xml).contains("<adverts>");
        assertThat(xml).contains("<id>1</id>");
        assertThat(xml).contains("<subject>Test Title &amp; Co</subject>");
        assertThat(xml).contains("<body><![CDATA[A beautiful <house>]]></body>");
        assertThat(xml).contains("<price>100000</price>");
        assertThat(xml).contains("<location>Casablanca</location>");
        assertThat(xml).contains("<image><url>url1.jpg</url></image>");
        assertThat(xml).contains("</adverts>");
    }

    @Test
    void testGenerateFeeds_EmptyList() {
        when(annonceRepository.findByStatusAndOrgId(AnnonceStatus.PUBLISHED, "org1"))
                .thenReturn(Collections.emptyList());

        String mubawabXml = syndicationService.generateMubawabFeed("org1");
        assertThat(mubawabXml).contains("<properties>\n</properties>");

        String avitoXml = syndicationService.generateAvitoFeed("org1");
        assertThat(avitoXml).contains("<adverts>\n</adverts>");
    }

    @Test
    void verifiedAgency_getsTheAtlasBadgeAndLink_andCdataCannotBeClosed() {
        com.example.backend.portal.ListingVerificationService verification =
                org.mockito.Mockito.mock(
                        com.example.backend.portal.ListingVerificationService.class);
        syndicationService.setVerification(verification);
        activeAnnonce.setDescription("Belle vue ]]> sur la mer");
        when(verification.badge(activeAnnonce))
                .thenReturn(
                        java.util.Optional.of("✓ Vérifié Atlas. Vérifier : https://x/verifie/1"));
        when(verification.verificationUrl(1L)).thenReturn("https://x/verifie/1");
        when(annonceRepository.findByStatusAndOrgId(AnnonceStatus.PUBLISHED, "org1"))
                .thenReturn(Arrays.asList(activeAnnonce));

        String mubawab = syndicationService.generateMubawabFeed("org1");
        assertThat(mubawab)
                .contains(
                        "<description><![CDATA[Belle vue ]]]]><![CDATA[> sur la mer\n\n"
                                + "✓ Vérifié Atlas. Vérifier : https://x/verifie/1]]></description>")
                .contains("<verification_url>https://x/verifie/1</verification_url>");
        assertThat(syndicationService.generateAvitoFeed("org1"))
                .contains("✓ Vérifié Atlas. Vérifier : https://x/verifie/1]]></body>");
    }

    @Test
    void unverifiedAgency_getsNoBadge() {
        com.example.backend.portal.ListingVerificationService verification =
                org.mockito.Mockito.mock(
                        com.example.backend.portal.ListingVerificationService.class);
        syndicationService.setVerification(verification);
        when(verification.badge(activeAnnonce)).thenReturn(java.util.Optional.empty());
        when(annonceRepository.findByStatusAndOrgId(AnnonceStatus.PUBLISHED, "org1"))
                .thenReturn(Arrays.asList(activeAnnonce));

        assertThat(syndicationService.generateMubawabFeed("org1"))
                .doesNotContain("Vérifié Atlas")
                .doesNotContain("verification_url");
    }

    @Test
    void uploadedPhotosAreGivenThroughThePublicPortalAddress() {
        Annonce a = new Annonce();
        a.setId(42L);
        a.setPhotos(Arrays.asList("https://cdn.example.ma/1.jpg", " "));
        java.util.Map<Long, java.util.List<Long>> uploaded =
                java.util.Map.of(42L, java.util.List.of(7L, 8L));

        assertThat(syndicationService.photoUrls(a, uploaded))
                .containsExactly(
                        "https://cdn.example.ma/1.jpg",
                        "http://localhost:4200/api/v1/portal/annonces/42/media/7",
                        "http://localhost:4200/api/v1/portal/annonces/42/media/8");
        assertThat(syndicationService.photoUrls(a, java.util.Map.of()))
                .containsExactly("https://cdn.example.ma/1.jpg");
    }
}
