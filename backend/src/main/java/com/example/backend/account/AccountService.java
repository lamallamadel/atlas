package com.example.backend.account;

import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.security.AgencyRole;
import com.example.backend.service.AnnonceMediaService;
import com.example.backend.service.FileStorageStrategy;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Compte de l'utilisateur connecté et coordonnées de son agence (Paramètres → Profil et
 * Informations). Nom, prénom et e-mail de connexion restent dans Keycloak ; Atlas garde le profil
 * professionnel (téléphone, présentation, photo) et les coordonnées de l'agence (adresse,
 * téléphone, e-mail, site, logo).
 */
@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    public static final int BIO_MAX = 600;
    public static final long IMAGE_MAX_BYTES = 5L * 1024 * 1024;

    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9 .()\\-]{8,24}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$");
    private static final Pattern WEBSITE =
            Pattern.compile("^https?://[a-z0-9.-]+\\.[a-z]{2,}(/\\S*)?$", Pattern.CASE_INSENSITIVE);

    public record AccountView(
            String userId,
            String name,
            String firstName,
            String lastName,
            String email,
            String phone,
            String bio,
            boolean hasPhoto,
            String role,
            String roleLabel,
            String orgId,
            String agencyName,
            boolean agencyVerified,
            /** Organisation de l'équipe Atlas : seule à lire les demandes de démo. */
            boolean atlasTeam,
            String brandColor,
            String accentColor,
            OnboardingState.Onboarding onboarding) {}

    public record ProfileUpdate(String phone, String bio) {}

    public record AgencyIdentityView(
            String orgId,
            String name,
            String addressLine,
            String city,
            String phone,
            String email,
            String website,
            boolean hasLogo,
            boolean verified,
            boolean canEdit,
            String publicPath,
            String brandColor,
            String accentColor) {}

    public record AgencyIdentityUpdate(
            String name,
            String addressLine,
            String city,
            String phone,
            String email,
            String website,
            String brandColor,
            String accentColor) {}

    public record ImageContent(InputStream stream, String contentType) {}

    /** Ce que la page Équipe ajoute à l'annuaire : dossiers en cours et photo. */
    public record MemberSummary(String userId, long openDossiers, boolean hasPhoto) {}

    private final OrganizationRepository organizations;
    private final UserProfileRepository profiles;
    private final FileStorageStrategy storage;
    private final DossierRepository dossiers;
    private final com.example.backend.repository.AgencyProfileRepository agencyProfiles;
    private com.example.backend.branding.AgencyBrandService brands;

    @org.springframework.beans.factory.annotation.Value("${atlas.portal.platform-org-id:ORG-001}")
    private String platformOrgId = "ORG-001";

    private OnboardingState onboarding;

    @org.springframework.beans.factory.annotation.Autowired
    void setOnboarding(OnboardingState onboarding) {
        this.onboarding = onboarding;
    }

    private OnboardingFunnel funnel;

    @org.springframework.beans.factory.annotation.Autowired
    void setFunnel(OnboardingFunnel funnel) {
        this.funnel = funnel;
    }

    @org.springframework.beans.factory.annotation.Autowired
    void setBrands(com.example.backend.branding.AgencyBrandService brands) {
        this.brands = brands;
    }

    public AccountService(
            OrganizationRepository organizations,
            UserProfileRepository profiles,
            FileStorageStrategy fileStorageStrategy,
            DossierRepository dossiers,
            com.example.backend.repository.AgencyProfileRepository agencyProfiles) {
        this.organizations = organizations;
        this.profiles = profiles;
        this.storage = fileStorageStrategy;
        this.dossiers = dossiers;
        this.agencyProfiles = agencyProfiles;
    }

    /**
     * Dossiers en cours et photo de chaque membre connu de l'agence (assigné à un dossier ou ayant
     * un profil). Réservé à l'administrateur et aux managers, qui voient tous les dossiers.
     */
    @Transactional(readOnly = true)
    public List<MemberSummary> members() {
        if (!AccessPolicy.isManagerOrAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Réservé à l'administrateur et aux managers.");
        }
        String orgId = TenantContext.getOrgId();
        Map<String, Long> open = new HashMap<>();
        for (Object[] row : dossiers.countOpenByAssignee()) {
            open.put((String) row[0], ((Number) row[1]).longValue());
        }
        Set<String> withPhoto = new HashSet<>();
        Set<String> users = new TreeSet<>(open.keySet());
        for (UserProfileEntity p : profiles.findByOrgId(orgId)) {
            users.add(p.getUserId());
            if (p.getPhotoPath() != null) {
                withPhoto.add(p.getUserId());
            }
        }
        return users.stream()
                .map(u -> new MemberSummary(u, open.getOrDefault(u, 0L), withPhoto.contains(u)))
                .toList();
    }

    // ── Compte ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public AccountView me() {
        Jwt jwt = currentJwt();
        String orgId = TenantContext.getOrgId();
        String userId = CurrentUser.id().orElse(null);
        OrganizationEntity org = organization(orgId);
        UserProfileEntity profile = profile(orgId, userId);
        AgencyRole role = AccessPolicy.currentRole();
        String phone =
                profile != null && profile.getPhone() != null
                        ? profile.getPhone()
                        : claim(jwt, "phone_number");
        return new AccountView(
                userId,
                CurrentUser.displayName().orElse(null),
                claim(jwt, "given_name"),
                claim(jwt, "family_name"),
                claim(jwt, "email"),
                phone,
                profile == null ? null : profile.getBio(),
                profile != null && profile.getPhotoPath() != null,
                role == null ? null : role.name(),
                role == null ? null : role.label(),
                orgId,
                agencyName(org, orgId),
                org != null && org.isVerified(),
                platformOrgId.equals(orgId),
                org == null ? null : org.getBrandColor(),
                org == null ? null : org.getAccentColor(),
                onboarding == null ? null : onboarding.of(org, orgId, phone));
    }

    @Transactional
    public AccountView updateProfile(ProfileUpdate update) {
        UserProfileEntity profile = profileForUpdate();
        String orgId = profile.getOrgId();
        boolean phoneWasMissing =
                onboarding != null && onboarding.missingPhone(orgId, me().phone());
        profile.setPhone(phone(update.phone(), "Le téléphone"));
        String bio = blankToNull(update.bio());
        if (bio != null && bio.length() > BIO_MAX) {
            throw new IllegalArgumentException(
                    "La présentation compte au plus " + BIO_MAX + " caractères.");
        }
        profile.setBio(bio);
        profiles.save(profile);
        if (phoneWasMissing && funnel != null && !onboarding.missingPhone(orgId, me().phone())) {
            funnel.done(OnboardingState.PROFILE_PHONE, orgId);
        }
        return me();
    }

    @Transactional
    public AccountView updatePhoto(MultipartFile file) {
        validate(file);
        UserProfileEntity profile = profileForUpdate();
        String previous = profile.getPhotoPath();
        profile.setPhotoPath(store(profile.getOrgId(), "profiles", file));
        profile.setPhotoContentType(file.getContentType());
        profiles.save(profile);
        deleteQuietly(previous);
        return me();
    }

    @Transactional
    public AccountView deletePhoto() {
        UserProfileEntity profile = profile(TenantContext.getOrgId(), requireUser());
        if (profile != null && profile.getPhotoPath() != null) {
            String previous = profile.getPhotoPath();
            profile.setPhotoPath(null);
            profile.setPhotoContentType(null);
            profiles.save(profile);
            deleteQuietly(previous);
        }
        return me();
    }

    @Transactional(readOnly = true)
    public ImageContent photo(String userId) {
        UserProfileEntity profile = profile(TenantContext.getOrgId(), userId);
        if (profile == null || profile.getPhotoPath() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Pas de photo");
        }
        return new ImageContent(
                storage.retrieve(profile.getPhotoPath()), profile.getPhotoContentType());
    }

    // ── Agence ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public AgencyIdentityView agency() {
        String orgId = TenantContext.getOrgId();
        OrganizationEntity org = organization(orgId);
        boolean canEdit = AccessPolicy.isManagerOrAdmin();
        if (org == null) {
            return new AgencyIdentityView(
                    orgId, orgId, null, null, null, null, null, false, false, canEdit, null, null,
                    null);
        }
        return new AgencyIdentityView(
                orgId,
                agencyName(org, orgId),
                org.getAddressLine(),
                org.getCity(),
                org.getContactPhone(),
                org.getContactEmail(),
                org.getWebsite(),
                org.getLogoPath() != null,
                org.isVerified(),
                canEdit,
                // Lot 4 : lien « Voir la page publique » ; null pour un propriétaire particulier.
                brands == null || org.isOwner()
                        ? null
                        : brands.brand(orgId)
                                .map(com.example.backend.branding.AgencyBrand::path)
                                .orElse(null),
                org.getBrandColor(),
                org.getAccentColor());
    }

    @Transactional
    public AgencyIdentityView updateAgency(AgencyIdentityUpdate update) {
        OrganizationEntity org = organizationForUpdate();
        String name = blankToNull(update.name());
        if (name == null) {
            throw new IllegalArgumentException("Indiquez le nom de l'agence.");
        }
        if (name.length() > 255) {
            throw new IllegalArgumentException("Le nom de l'agence est trop long.");
        }
        // Couleurs vérifiées avant toute modification : un refus ne touche à rien.
        String brandColor =
                com.example.backend.branding.BrandColors.normalize(
                        update.brandColor(), "La couleur principale");
        String accentColor =
                com.example.backend.branding.BrandColors.normalize(
                        update.accentColor(), "La couleur d'accent");
        org.setDisplayName(name);
        // Un seul nom partout (portail, bourse aux mandats, e-mails) : le profil suit.
        agencyProfiles
                .findByOrgId(org.getOrgId())
                .ifPresent(
                        p -> {
                            p.setDisplayName(name);
                            agencyProfiles.save(p);
                        });
        boolean contactWasMissing = !org.isOwner() && OnboardingState.missingContact(org);
        org.setAddressLine(limit(update.addressLine(), 255, "L'adresse"));
        org.setCity(limit(update.city(), 120, "La ville"));
        org.setContactPhone(phone(update.phone(), "Le téléphone de l'agence"));
        org.setContactEmail(email(update.email()));
        org.setWebsite(website(update.website()));
        org.setBrandColor(brandColor);
        org.setAccentColor(accentColor);
        organizations.save(org);
        if (contactWasMissing && funnel != null && !OnboardingState.missingContact(org)) {
            funnel.done(OnboardingState.AGENCY_INFO, org.getOrgId());
        }
        return agency();
    }

    @Transactional
    public AgencyIdentityView updateLogo(MultipartFile file) {
        validate(file);
        OrganizationEntity org = organizationForUpdate();
        String previous = org.getLogoPath();
        org.setLogoPath(store(org.getOrgId(), "agency", file));
        org.setLogoContentType(file.getContentType());
        organizations.save(org);
        deleteQuietly(previous);
        return agency();
    }

    @Transactional
    public AgencyIdentityView deleteLogo() {
        OrganizationEntity org = organizationForUpdate();
        String previous = org.getLogoPath();
        if (previous != null) {
            org.setLogoPath(null);
            org.setLogoContentType(null);
            organizations.save(org);
            deleteQuietly(previous);
        }
        return agency();
    }

    @Transactional(readOnly = true)
    public ImageContent logo() {
        OrganizationEntity org = organization(TenantContext.getOrgId());
        if (org == null || org.getLogoPath() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Pas de logo");
        }
        return new ImageContent(storage.retrieve(org.getLogoPath()), org.getLogoContentType());
    }

    // ── Validation ────────────────────────────────────────────────────────────

    static String phone(String value, String what) {
        String v = blankToNull(value);
        if (v == null) {
            return null;
        }
        long digits = v.chars().filter(Character::isDigit).count();
        if (!PHONE.matcher(v).matches() || digits < 8 || digits > 15) {
            throw new IllegalArgumentException(
                    what + " n'est pas valide (ex. +212 6 61 23 45 67).");
        }
        return v.replaceAll("\\s+", " ");
    }

    static String email(String value) {
        String v = blankToNull(value);
        if (v == null) {
            return null;
        }
        if (v.length() > 255 || !EMAIL.matcher(v).matches()) {
            throw new IllegalArgumentException("L'e-mail de l'agence n'est pas valide.");
        }
        return v.toLowerCase(Locale.ROOT);
    }

    /** Adresse du site : « agence.ma » devient « https://agence.ma ». */
    static String website(String value) {
        String v = blankToNull(value);
        if (v == null) {
            return null;
        }
        if (!v.matches("(?i)^https?://.*")) {
            v = "https://" + v;
        }
        if (v.length() > 255 || !WEBSITE.matcher(v).matches()) {
            throw new IllegalArgumentException("L'adresse du site n'est pas valide.");
        }
        return v;
    }

    private static String limit(String value, int max, String what) {
        String v = blankToNull(value);
        if (v != null && v.length() > max) {
            throw new IllegalArgumentException(what + " est trop longue.");
        }
        return v;
    }

    private static void validate(MultipartFile file) {
        if (file != null && file.getSize() > IMAGE_MAX_BYTES) {
            throw new IllegalArgumentException("Image trop lourde (5 Mo au plus).");
        }
        AnnonceMediaService.validateImage(file);
    }

    // ── Accès ─────────────────────────────────────────────────────────────────

    private UserProfileEntity profileForUpdate() {
        String orgId = TenantContext.getOrgId();
        String userId = requireUser();
        UserProfileEntity profile = profile(orgId, userId);
        if (profile == null) {
            profile = new UserProfileEntity();
            profile.setOrgId(orgId);
            profile.setUserId(userId);
        }
        return profile;
    }

    /** Coordonnées de l'agence : l'administrateur et les managers les modifient. */
    private OrganizationEntity organizationForUpdate() {
        if (!AccessPolicy.isManagerOrAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Seuls l'administrateur et les managers modifient les informations de"
                            + " l'agence.");
        }
        String orgId = TenantContext.getOrgId();
        OrganizationEntity org = organization(orgId);
        if (org == null) {
            org = new OrganizationEntity();
            org.setOrgId(orgId);
            org.setOrgType(OrganizationEntity.TYPE_AGENCY);
        }
        return org;
    }

    private String requireUser() {
        return CurrentUser.id()
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Connexion"));
    }

    private OrganizationEntity organization(String orgId) {
        return orgId == null ? null : organizations.findByOrgId(orgId).orElse(null);
    }

    private UserProfileEntity profile(String orgId, String userId) {
        if (orgId == null || userId == null) {
            return null;
        }
        return profiles.findByOrgIdAndUserId(orgId, userId).orElse(null);
    }

    private String store(String orgId, String folder, MultipartFile file) {
        String ext =
                switch (file.getContentType()) {
                    case "image/png" -> ".png";
                    case "image/webp" -> ".webp";
                    default -> ".jpg";
                };
        try (InputStream in = file.getInputStream()) {
            return storage.storeInFolder(
                    orgId,
                    folder,
                    UUID.randomUUID() + ext,
                    in,
                    file.getSize(),
                    file.getContentType());
        } catch (IOException e) {
            throw new IllegalArgumentException("Fichier illisible", e);
        }
    }

    private void deleteQuietly(String path) {
        if (path == null) {
            return;
        }
        try {
            storage.delete(path);
        } catch (RuntimeException e) {
            log.warn("Ancienne image non supprimée : {}", e.getMessage());
        }
    }

    private static String agencyName(OrganizationEntity org, String orgId) {
        return org != null && org.getDisplayName() != null && !org.getDisplayName().isBlank()
                ? org.getDisplayName()
                : orgId;
    }

    private static Jwt currentJwt() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof Jwt jwt ? jwt : null;
    }

    private static String claim(Jwt jwt, String name) {
        if (jwt == null) {
            return null;
        }
        String value = jwt.getClaimAsString(name);
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
