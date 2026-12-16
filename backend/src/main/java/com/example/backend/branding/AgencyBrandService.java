package com.example.backend.branding;

import com.example.backend.entity.OrganizationEntity;
import com.example.backend.mandate.AgencyDirectoryService;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.service.FileStorageStrategy;
import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Marque des agences vue par leurs clients (lot 4) : fiche annonce et page agence du portail,
 * e-mails, documents imprimables. Lecture sans filtre d'organisation : le portail et les envois
 * après validation n'ont pas d'agence courante, l'identifiant est toujours passé explicitement.
 */
@Service
public class AgencyBrandService {

    private static final Logger log = LoggerFactory.getLogger(AgencyBrandService.class);

    /** Au-delà, le logo n'est pas incorporé aux documents (il est déjà limité à 5 Mo à l'envoi). */
    static final int MAX_EMBEDDED_LOGO_BYTES = 5 * 1024 * 1024;

    public record Logo(byte[] bytes, String contentType) {}

    private final OrganizationRepository organizations;
    private final AgencyDirectoryService directory;
    private final FileStorageStrategy storage;
    private final String publicBaseUrl;

    public AgencyBrandService(
            OrganizationRepository organizations,
            AgencyDirectoryService directory,
            FileStorageStrategy fileStorageStrategy,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl) {
        this.organizations = organizations;
        this.directory = directory;
        this.storage = fileStorageStrategy;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** Marque d'une agence ; vide pour un particulier (organisation OWNER) ou inconnue. */
    public Optional<AgencyBrand> brand(String orgId) {
        if (orgId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(brands(List.of(orgId)).get(orgId));
    }

    /** Marques de plusieurs agences en deux requêtes (cartes de recherche). */
    public Map<String, AgencyBrand> brands(Collection<String> orgIds) {
        Map<String, AgencyBrand> out = new HashMap<>();
        List<String> ids = orgIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return out;
        }
        List<OrganizationEntity> agencies =
                organizations.findByOrgIdIn(ids).stream().filter(o -> !o.isOwner()).toList();
        Map<String, String> names =
                directory.names(agencies.stream().map(OrganizationEntity::getOrgId).toList());
        for (OrganizationEntity o : agencies) {
            out.put(o.getOrgId(), toBrand(o, names.get(o.getOrgId())));
        }
        return out;
    }

    /** Page agence : la clé est la fin de l'adresse. */
    public Optional<AgencyBrand> byKey(String key) {
        if (key == null || key.isBlank() || key.length() > 16) {
            return Optional.empty();
        }
        return organizations
                .findByPublicKey(key)
                .filter(o -> !o.isOwner() && !o.isSuspended())
                .map(o -> toBrand(o, directory.agencyName(o.getOrgId())));
    }

    public Optional<Logo> logo(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        return organizations
                .findByPublicKey(key)
                .filter(o -> !o.isOwner() && !o.isSuspended() && o.getLogoPath() != null)
                .flatMap(this::read);
    }

    /**
     * Logo incorporé (data URI) pour un document autonome ; null sans logo ou s'il est illisible.
     */
    public String logoDataUri(AgencyBrand brand) {
        if (brand == null || !brand.hasLogo()) {
            return null;
        }
        return organizations
                .findByOrgId(brand.orgId())
                .flatMap(this::read)
                .map(
                        l ->
                                "data:"
                                        + l.contentType()
                                        + ";base64,"
                                        + Base64.getEncoder().encodeToString(l.bytes()))
                .orElse(null);
    }

    /** Adresse absolue du logo (e-mails) ; null sans logo. */
    public String absoluteLogoUrl(AgencyBrand brand) {
        return brand == null || brand.logoPath() == null ? null : publicBaseUrl + brand.logoPath();
    }

    /** Adresse absolue de la page agence (e-mails, documents). */
    public String absolutePageUrl(AgencyBrand brand) {
        return brand == null || brand.path() == null ? null : publicBaseUrl + brand.path();
    }

    private AgencyBrand toBrand(OrganizationEntity o, String name) {
        return new AgencyBrand(
                o.getOrgId(),
                o.getPublicKey(),
                name == null || name.isBlank() ? o.getOrgId() : name,
                o.isVerified(),
                blankToNull(o.getAddressLine()),
                blankToNull(o.getCity()),
                blankToNull(o.getContactPhone()),
                blankToNull(o.getContactEmail()),
                blankToNull(o.getWebsite()),
                o.getLogoPath() != null,
                o.getUpdatedAt(),
                o.getBrandColor(),
                o.getAccentColor());
    }

    private Optional<Logo> read(OrganizationEntity o) {
        try (InputStream in = storage.retrieve(o.getLogoPath())) {
            byte[] bytes = in.readNBytes(MAX_EMBEDDED_LOGO_BYTES + 1);
            if (bytes.length > MAX_EMBEDDED_LOGO_BYTES) {
                return Optional.empty();
            }
            String type = o.getLogoContentType() == null ? "image/png" : o.getLogoContentType();
            return Optional.of(new Logo(bytes, type));
        } catch (IOException | RuntimeException e) {
            log.warn("Logo de l'agence {} illisible : {}", o.getOrgId(), e.getMessage());
            return Optional.empty();
        }
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
