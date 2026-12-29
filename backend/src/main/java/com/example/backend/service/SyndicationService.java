package com.example.backend.service;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.repository.AnnonceRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SyndicationService {

    private final AnnonceRepository annonceRepository;

    /** Badge « Vérifié Atlas » ajouté au texte diffusé (absent : flux sans badge). */
    private com.example.backend.portal.ListingVerificationService verification;

    public SyndicationService(AnnonceRepository annonceRepository) {
        this.annonceRepository = annonceRepository;
    }

    /** Photos importées dans Atlas, publiées par le portail public (absent : photos externes). */
    private AnnonceMediaService media;

    @org.springframework.beans.factory.annotation.Value(
            "${atlas.consent.public-base-url:http://localhost:4200}")
    private String publicBaseUrl = "http://localhost:4200";

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setMedia(AnnonceMediaService media) {
        this.media = media;
    }

    /**
     * Adresses des photos d'une annonce : liens externes, puis photos importées dans Atlas, servies
     * publiquement par le portail tant que l'annonce est publiée.
     */
    List<String> photoUrls(Annonce a, java.util.Map<Long, List<Long>> uploaded) {
        List<String> urls = new java.util.ArrayList<>();
        if (a.getPhotos() != null) {
            a.getPhotos().stream().filter(p -> p != null && !p.isBlank()).forEach(urls::add);
        }
        String base = publicBaseUrl.replaceAll("/+$", "");
        for (Long mediaId : uploaded.getOrDefault(a.getId(), List.of())) {
            urls.add(base + "/api/v1/portal/annonces/" + a.getId() + "/media/" + mediaId);
        }
        return urls;
    }

    private java.util.Map<Long, List<Long>> uploaded(List<Annonce> annonces) {
        return media == null
                ? java.util.Map.of()
                : media.uploadedPhotoIds(annonces.stream().map(Annonce::getId).toList());
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setVerification(
            com.example.backend.portal.ListingVerificationService verification) {
        this.verification = verification;
    }

    /**
     * Texte diffusé : la description, puis la mention « Vérifié Atlas » et son lien quand l'agence
     * est vérifiée. Protégé pour un bloc CDATA (une séquence « ]]> » ne peut pas le fermer).
     */
    String body(Annonce a) {
        String text = a.getDescription() != null ? a.getDescription() : "";
        if (verification != null) {
            java.util.Optional<String> badge = verification.badge(a);
            if (badge.isPresent()) {
                text = text.isBlank() ? badge.get() : text + "\n\n" + badge.get();
            }
        }
        return text.replace("]]>", "]]]]><![CDATA[>");
    }

    /** Élément structuré du lien de vérification (ignoré par un portail qui ne le lit pas). */
    private void verificationElement(StringBuilder xml, Annonce a) {
        if (verification != null && verification.badge(a).isPresent()) {
            xml.append("    <verification_url>")
                    .append(escapeXml(verification.verificationUrl(a.getId())))
                    .append("</verification_url>\n");
        }
    }

    @Transactional(readOnly = true)
    public String generateMubawabFeed(String orgId) {
        List<Annonce> activeAnnonces =
                annonceRepository.findByStatusAndOrgId(AnnonceStatus.PUBLISHED, orgId);
        java.util.Map<Long, List<Long>> uploaded = uploaded(activeAnnonces);

        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<properties>\n");

        for (Annonce a : activeAnnonces) {
            xml.append("  <property>\n");
            xml.append("    <reference>")
                    .append(escapeXml(a.getId().toString()))
                    .append("</reference>\n");
            xml.append("    <title>").append(escapeXml(a.getTitle())).append("</title>\n");
            xml.append("    <description><![CDATA[").append(body(a)).append("]]></description>\n");
            verificationElement(xml, a);
            xml.append("    <price>")
                    .append(a.getPrice() != null ? a.getPrice().toString() : "0")
                    .append("</price>\n");
            xml.append("    <currency>")
                    .append(escapeXml(a.getCurrency() != null ? a.getCurrency() : "MAD"))
                    .append("</currency>\n");
            xml.append("    <city>").append(escapeXml(a.getCity())).append("</city>\n");
            xml.append("    <address>")
                    .append(
                            escapeXml(
                                    com.example.backend.dto.PublicAnnonceResponse.publicAddress(a)))
                    .append("</address>\n");
            xml.append("    <category>").append(escapeXml(a.getCategory())).append("</category>\n");
            xml.append("    <type>")
                    .append(a.getType() != null ? escapeXml(a.getType().name()) : "")
                    .append("</type>\n");
            xml.append("    <surface>")
                    .append(a.getSurface() != null ? a.getSurface() : 0)
                    .append("</surface>\n");

            List<String> photos = photoUrls(a, uploaded);
            if (!photos.isEmpty()) {
                xml.append("    <pictures>\n");
                for (String photo : photos) {
                    xml.append("      <picture>").append(escapeXml(photo)).append("</picture>\n");
                }
                xml.append("    </pictures>\n");
            }
            xml.append("  </property>\n");
        }

        xml.append("</properties>");
        return xml.toString();
    }

    @Transactional(readOnly = true)
    public String generateAvitoFeed(String orgId) {
        // Avito format could be slightly different, but we'll use a standard XML approach here.
        // Similar to Mubawab but tailored to Avito's specific tags if needed.
        List<Annonce> activeAnnonces =
                annonceRepository.findByStatusAndOrgId(AnnonceStatus.PUBLISHED, orgId);
        java.util.Map<Long, List<Long>> uploaded = uploaded(activeAnnonces);

        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<adverts>\n");

        for (Annonce a : activeAnnonces) {
            xml.append("  <advert>\n");
            xml.append("    <id>").append(escapeXml(a.getId().toString())).append("</id>\n");
            xml.append("    <subject>").append(escapeXml(a.getTitle())).append("</subject>\n");
            xml.append("    <body><![CDATA[").append(body(a)).append("]]></body>\n");
            verificationElement(xml, a);
            xml.append("    <price>")
                    .append(a.getPrice() != null ? a.getPrice().toString() : "0")
                    .append("</price>\n");
            xml.append("    <location>").append(escapeXml(a.getCity())).append("</location>\n");

            List<String> photos = photoUrls(a, uploaded);
            if (!photos.isEmpty()) {
                xml.append("    <images>\n");
                for (String photo : photos) {
                    xml.append("      <image><url>")
                            .append(escapeXml(photo))
                            .append("</url></image>\n");
                }
                xml.append("    </images>\n");
            }
            xml.append("  </advert>\n");
        }

        xml.append("</adverts>");
        return xml.toString();
    }

    private String escapeXml(String input) {
        if (input == null) {
            return "";
        }
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
