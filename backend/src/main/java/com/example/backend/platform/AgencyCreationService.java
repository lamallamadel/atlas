package com.example.backend.platform;

import com.example.backend.billing.SubscriptionService;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.OrganizationSettings;
import com.example.backend.mandate.OrgScope;
import com.example.backend.referral.ReferralAttributionService;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.service.ReferentialSeedingService;
import jakarta.persistence.EntityManager;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Crée une agence prête à l'emploi : organisation, référentiels, réglages, essai et compte de son
 * premier administrateur. Tout ou rien (R-PLT-11) : la base est écrite avant l'annuaire, donc un
 * refus de l'annuaire annule la base ; et si la transaction échoue ensuite, le compte est supprimé.
 */
@Service
public class AgencyCreationService {

    private static final Logger log = LoggerFactory.getLogger(AgencyCreationService.class);
    private static final String ID_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int SLUG_MAX = 30;

    public record CreateRequest(
            String name,
            String city,
            String phone,
            String contactEmail,
            String adminFirstName,
            String adminLastName,
            String adminEmail,
            Long requestId,
            /** Démo gagnée d'où vient l'agence (SF-04, EX-DEM-026) ; vide sinon. */
            Long demoDossierId) {}

    /**
     * {@code invitationSent} faux : l'agence existe, l'e-mail de son administrateur est à renvoyer.
     */
    public record Created(String orgId, String name, String adminUserId, boolean invitationSent) {}

    private final OrganizationRepository organizations;
    private final OrganizationSettingsRepository settings;
    private final ReferentialSeedingService referentials;
    private final SubscriptionService subscriptions;
    private final AgencyRequestService requests;
    private final AgencyAdminDirectory directory;
    private final DemoAgencyService demos;
    private final ReferralAttributionService referrals;
    private final OrgScope orgScope;
    private final EntityManager entityManager;

    AgencyCreationService(
            OrganizationRepository organizations,
            OrganizationSettingsRepository settings,
            ReferentialSeedingService referentials,
            SubscriptionService subscriptions,
            AgencyRequestService requests,
            AgencyAdminDirectory directory,
            DemoAgencyService demos,
            ReferralAttributionService referrals,
            OrgScope orgScope,
            EntityManager entityManager) {
        this.organizations = organizations;
        this.settings = settings;
        this.referentials = referentials;
        this.subscriptions = subscriptions;
        this.requests = requests;
        this.directory = directory;
        this.demos = demos;
        this.referrals = referrals;
        this.orgScope = orgScope;
        this.entityManager = entityManager;
    }

    @Transactional
    public Created create(CreateRequest in) {
        String name =
                PlatformErrors.requireText(
                        in.name(), 255, "NAME_REQUIRED: indiquez le nom de l'agence.");
        String city =
                PlatformErrors.requireText(in.city(), 120, "CITY_REQUIRED: indiquez la ville.");
        String firstName =
                PlatformErrors.requireText(
                        in.adminFirstName(),
                        120,
                        "FIRST_NAME_REQUIRED: indiquez le prénom de l'administrateur.");
        String lastName =
                PlatformErrors.requireText(
                        in.adminLastName(),
                        120,
                        "LAST_NAME_REQUIRED: indiquez le nom de l'administrateur.");
        String adminEmail = AgencyRequestService.email(in.adminEmail());
        String phone = isBlank(in.phone()) ? null : AgencyRequestService.phone(in.phone());
        String contactEmail =
                isBlank(in.contactEmail())
                        ? adminEmail
                        : AgencyRequestService.email(in.contactEmail());
        AgencyRequestEntity request =
                in.requestId() == null ? null : requests.pending(in.requestId());
        Map<String, Object> demoProfile =
                in.demoDossierId() == null ? null : demos.claim(in.demoDossierId());

        OrganizationEntity org = new OrganizationEntity();
        org.setOrgId(newOrgId(name));
        org.setOrgType(OrganizationEntity.TYPE_AGENCY);
        org.setDisplayName(name);
        org.setCity(city);
        org.setContactPhone(phone);
        org.setContactEmail(contactEmail);
        if (demoProfile != null) {
            org.setDemoDossierId(in.demoDossierId());
            org.setDemoProfile(demoProfile);
        }
        organizations.save(org);
        String orgId = org.getOrgId();

        orgScope.run(
                orgId,
                () -> {
                    referentials.seedDefaultReferentialsForOrg(orgId);
                    OrganizationSettings s = new OrganizationSettings();
                    s.setOrgId(orgId);
                    s.setSettings(new HashMap<>());
                    settings.save(s);
                });
        subscriptions.openTrial(orgId);
        if (demoProfile != null) {
            // Agence recommandée : son essai est plus long (R-PAR-11).
            referrals.linkDemo(in.demoDossierId(), orgId);
        }
        if (request != null) {
            requests.accepted(request, orgId);
        }
        // Toute contrainte de la base se voit ici, avant de toucher à l'annuaire.
        entityManager.flush();

        String userId =
                directory.create(
                        new AgencyAdminDirectory.AdminAccount(
                                adminEmail, firstName, lastName, orgId));
        removeAccountOnRollback(userId);
        boolean sent = directory.sendInvitation(orgId, userId);
        log.info("Agence créée : org={}, administrateur={}, invitation={}", orgId, userId, sent);
        return new Created(orgId, name, userId, sent);
    }

    private void removeAccountOnRollback(String userId) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) {
                            directory.remove(userId);
                        }
                    }
                });
    }

    private String newOrgId(String name) {
        String base = "AG-" + slug(name) + "-";
        String candidate;
        do {
            StringBuilder b = new StringBuilder(base);
            for (int i = 0; i < 4; i++) {
                b.append(ID_CHARS.charAt(RANDOM.nextInt(ID_CHARS.length())));
            }
            candidate = b.toString();
        } while (organizations.findByOrgId(candidate).isPresent());
        return candidate;
    }

    /** Lettres latines, chiffres et tirets ; « AGENCE » quand il ne reste rien (nom en arabe). */
    static String slug(String name) {
        String ascii =
                Normalizer.normalize(name, Normalizer.Form.NFD)
                        .replaceAll("\\p{M}+", "")
                        .toUpperCase(Locale.ROOT)
                        .replaceAll("[^A-Z0-9]+", "-");
        String cut = ascii.length() <= SLUG_MAX ? ascii : ascii.substring(0, SLUG_MAX);
        String slug = cut.replaceAll("^-+|-+$", "");
        return slug.isEmpty() ? "AGENCE" : slug;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
