package com.example.backend.account;

import com.example.backend.billing.SubscriptionService;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.security.AccessPolicy;
import com.example.backend.security.AgencyRole;
import com.example.backend.util.CurrentUser;
import com.example.backend.voice.VoiceProviderConfigRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Mise en route du compte connecté (docs/PLAN_AUTH_ONBOARDING.md, phase 2), calculée à chaque
 * lecture de {@code GET /api/v1/me} à partir des données elles-mêmes : rien n'est stocké, une étape
 * disparaît dès que la donnée existe (reprise naturelle, aucune double soumission possible).
 *
 * <p>Seules des étapes <em>bloquantes</em> figurent ici : l'écran les impose avant le reste de
 * l'espace pro. Les suggestions facultatives (logo, équipe, première annonce) restent dans la liste
 * de démarrage de {@code /pro/bienvenue}.
 *
 * <ul>
 *   <li>{@code AGENCY_INFO} : l'administrateur d'une agence sans ville ou sans téléphone de
 *       contact (repris sur la page publique, les fiches et les e-mails aux clients).
 *   <li>{@code PROFILE_PHONE} : un membre sans téléphone professionnel quand l'agence appelle par
 *       Twilio (l'appel sonne d'abord sur ce numéro, sinon 409 {@code AGENT_PHONE_REQUIRED}).
 * </ul>
 *
 * <p>Rien n'est bloquant pour l'équipe Atlas, ni pour une agence en lecture seule (elle ne pourrait
 * pas enregistrer l'étape et resterait enfermée).
 */
@Component
public class OnboardingState {

    public static final String AGENCY_INFO = "AGENCY_INFO";
    public static final String PROFILE_PHONE = "PROFILE_PHONE";

    /** Adresse de l'écran de mise en route (une seule page, qui affiche l'étape en cours). */
    public static final String ROUTE = "/pro/mise-en-route";

    public record Onboarding(String persona, List<String> pending, String next) {

        static Onboarding none(String persona) {
            return new Onboarding(persona, List.of(), null);
        }
    }

    private final VoiceProviderConfigRepository voice;
    private final SubscriptionService subscriptions;

    public OnboardingState(
            VoiceProviderConfigRepository voice, SubscriptionService subscriptions) {
        this.voice = voice;
        this.subscriptions = subscriptions;
    }

    public Onboarding of(OrganizationEntity org, String orgId, String phone) {
        if (CurrentUser.hasAnyRole("SUPER_ADMIN", "MODERATOR")) {
            return Onboarding.none("PLATFORM");
        }
        AgencyRole role = AccessPolicy.currentRole();
        String persona = role == AgencyRole.ADMIN ? "AGENCY_ADMIN" : "AGENCY_MEMBER";
        // Le comptable (SF-25) n'appelle pas de client : son téléphone n'est pas une étape.
        if (role == AgencyRole.ACCOUNTANT
                || org == null
                || org.isOwner()
                || OrganizationEntity.TYPE_PLATFORM.equals(org.getOrgType())
                || !subscriptions.access(orgId).canWrite()) {
            return Onboarding.none(persona);
        }
        List<String> pending = new ArrayList<>();
        if (role == AgencyRole.ADMIN && missingContact(org)) {
            pending.add(AGENCY_INFO);
        }
        if (missingPhone(orgId, phone)) {
            pending.add(PROFILE_PHONE);
        }
        return new Onboarding(persona, List.copyOf(pending), pending.isEmpty() ? null : ROUTE);
    }

    /** Étape AGENCY_INFO à faire : la ville ou le téléphone de l'agence manque. */
    static boolean missingContact(OrganizationEntity org) {
        return blank(org.getCity()) || blank(org.getContactPhone());
    }

    /** Étape PROFILE_PHONE à faire : l'agence appelle par Twilio et le membre n'a pas de numéro. */
    boolean missingPhone(String orgId, String phone) {
        return blank(phone) && voice.findByOrgId(orgId).map(v -> v.isEnabled()).orElse(false);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
