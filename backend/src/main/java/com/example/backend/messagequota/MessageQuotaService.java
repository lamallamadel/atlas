package com.example.backend.messagequota;

import com.example.backend.billing.AgencyPlan;
import com.example.backend.billing.Plan;
import com.example.backend.billing.PlanLimits;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.repository.SmsProviderConfigRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import java.time.Clock;
import java.time.YearMonth;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Messages inclus dans l'abonnement (SF-08, quotas validés le 2026-12-14), pour les agences qui
 * envoient par un compte d'Atlas ({@link MessageBillingMode#ATLAS}).
 *
 * <ul>
 *   <li>Quota mensuel par utilisateur payé, mis en commun dans l'agence (grille du 2026-12-29) : 50
 *       (Essentiel), 100 (Agence), 150 (Premium), 200 (Réseau) ; pendant l'essai, celui du niveau
 *       et des utilisateurs de l'essai ({@link AgencyPlan}).
 *   <li>Comptent : les messages WhatsApp à modèle (1 unité) et les SMS (10 unités). Les réponses
 *       libres dans la fenêtre de 24 h ne comptent pas.
 *   <li>Au-delà du quota et des packs du mois, les envois à modèle et les SMS sont refusés jusqu'au
 *       mois suivant ; les réponses dans la fenêtre de 24 h continuent.
 *   <li>Pack : 500 unités pour 250 MAD HT, valable le mois où il est ajouté. Le paiement du pack
 *       n'est pas branché : l'équipe Atlas l'ajoute après paiement ({@link #addPacks}).
 *   <li>Les agences sur leurs propres comptes ({@link MessageBillingMode#AGENCY}) ne sont pas
 *       comptées, ni la plateforme elle-même (codes de signature du propriétaire).
 * </ul>
 *
 * Le contrôle se fait avant l'envoi et le compte après le succès : deux envois simultanés au bord
 * du quota peuvent le dépasser d'un message, jamais plus.
 */
@Service
public class MessageQuotaService {

    private static final Logger log = LoggerFactory.getLogger(MessageQuotaService.class);

    public static final int WHATSAPP_TEMPLATE_UNITS = 1;
    public static final int SMS_UNITS = 10;
    public static final int PACK_UNITS = 500;
    public static final long PACK_PRICE_HT_CENTS = 25_000;
    public static final int WARN_PERCENT = 80;
    public static final int MAX_PACKS_AT_ONCE = 20;

    public record Status(
            String period,
            MessageBillingMode whatsappMode,
            MessageBillingMode smsMode,
            /** Au moins un canal passe par Atlas : le quota s'applique. */
            boolean counted,
            Plan plan,
            /** Utilisateurs qui comptent pour le quota. */
            int seats,
            int includedUnits,
            int packUnits,
            int usedUnits,
            int remainingUnits,
            int smsUnits,
            int packSize,
            long packPriceHtCents) {}

    private final MessageQuotaUsageRepository usages;
    private final AgencyPlan agencyPlan;
    private final WhatsAppProviderConfigRepository whatsappConfigs;
    private final SmsProviderConfigRepository smsConfigs;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public MessageQuotaService(
            MessageQuotaUsageRepository usages,
            AgencyPlan agencyPlan,
            WhatsAppProviderConfigRepository whatsappConfigs,
            SmsProviderConfigRepository smsConfigs,
            ApplicationEventPublisher events,
            Optional<Clock> clock) {
        this.usages = usages;
        this.agencyPlan = agencyPlan;
        this.whatsappConfigs = whatsappConfigs;
        this.smsConfigs = smsConfigs;
        this.events = events;
        this.clock = clock.orElse(Clock.systemDefaultZone());
    }

    /** Messages inclus par mois pour un niveau et un nombre d'utilisateurs. */
    public static int included(Plan plan, int seats) {
        return PlanLimits.of(plan).messages(seats);
    }

    private int included(String orgId) {
        AgencyPlan.Effective e = agencyPlan.fresh(orgId);
        return e.limits().messages(e.seats());
    }

    String period() {
        return YearMonth.now(clock).toString();
    }

    /** L'envoi de {@code units} unités tient dans le quota et les packs du mois. */
    @Transactional(readOnly = true)
    public boolean allows(String orgId, int units) {
        Optional<MessageQuotaUsageEntity> u = usages.findByOrgIdAndPeriod(orgId, period());
        int used = u.map(MessageQuotaUsageEntity::getUsedUnits).orElse(0);
        int packs = u.map(MessageQuotaUsageEntity::getPackUnits).orElse(0);
        return used + units <= included(orgId) + packs;
    }

    /** Compte un envoi réussi ; alerte l'agence à 80 % puis à 100 % de son quota du mois. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String orgId, int units) {
        MessageQuotaUsageEntity u = lockOrCreate(orgId);
        u.setUsedUnits(u.getUsedUnits() + units);
        int total = included(orgId) + u.getPackUnits();
        int level = alertLevel(u.getUsedUnits(), total);
        if (level > u.getAlertLevel()) {
            u.setAlertLevel(level);
            events.publishEvent(alert(orgId, level, u.getUsedUnits(), total));
        }
        usages.save(u);
    }

    static int alertLevel(int used, int total) {
        if (total <= 0 || used >= total) {
            return 100;
        }
        return used * 100 >= total * WARN_PERCENT ? WARN_PERCENT : 0;
    }

    private static AgencyAlert alert(String orgId, int level, int used, int total) {
        return level >= 100
                ? AgencyAlert.of(
                        orgId,
                        "Messages inclus épuisés ce mois",
                        "Votre agence a utilisé ses "
                                + total
                                + " messages inclus. Les messages à modèle et les SMS reprendront"
                                + " le mois prochain, ou dès l'ajout d'un pack de "
                                + PACK_UNITS
                                + " messages. Les réponses dans les 24 h continuent.",
                        "/pro/parametres/abonnement")
                : AgencyAlert.of(
                        orgId,
                        "80 % des messages inclus utilisés",
                        "Votre agence a utilisé "
                                + used
                                + " de ses "
                                + total
                                + " messages inclus ce mois.",
                        "/pro/parametres/abonnement");
    }

    private MessageQuotaUsageEntity lockOrCreate(String orgId) {
        String period = period();
        Optional<MessageQuotaUsageEntity> found = usages.lockByOrgIdAndPeriod(orgId, period);
        if (found.isPresent()) {
            return found.get();
        }
        try {
            MessageQuotaUsageEntity u = new MessageQuotaUsageEntity();
            u.setOrgId(orgId);
            u.setPeriod(period);
            return usages.saveAndFlush(u);
        } catch (DataIntegrityViolationException e) {
            // Créée en même temps par un autre envoi.
            log.debug("Compteur de messages déjà créé pour {} {}", orgId, period);
            return usages.lockByOrgIdAndPeriod(orgId, period).orElseThrow();
        }
    }

    /**
     * Point d'extension du pack : appelé par l'équipe Atlas une fois le pack payé (le paiement en
     * ligne n'est pas branché). Ajoute {@code count} × 500 unités au mois en cours.
     */
    @Transactional
    public Status addPacks(String orgId, int count) {
        if (count < 1 || count > MAX_PACKS_AT_ONCE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "PACKS_INVALID: entre 1 et " + MAX_PACKS_AT_ONCE + " packs.");
        }
        MessageQuotaUsageEntity u = lockOrCreate(orgId);
        u.setPackUnits(u.getPackUnits() + count * PACK_UNITS);
        int total = included(orgId) + u.getPackUnits();
        // De nouvelles unités : les alertes pourront repartir.
        u.setAlertLevel(alertLevel(u.getUsedUnits(), total) < 100 ? 0 : 100);
        usages.save(u);
        return status(orgId);
    }

    /** L'équipe Atlas branche (ou débranche) l'agence sur ses comptes. */
    @Transactional
    public Status setModes(String orgId, MessageBillingMode whatsapp, MessageBillingMode sms) {
        int changed = 0;
        if (whatsapp != null) {
            changed += whatsappConfigs.updateBillingMode(orgId, whatsapp.name());
        }
        if (sms != null) {
            changed += smsConfigs.updateBillingMode(orgId, sms.name());
        }
        if (changed == 0 && (whatsapp != null || sms != null)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "PROVIDER_CONFIG_NOT_FOUND: aucun compte WhatsApp ou SMS pour cette agence.");
        }
        return status(orgId);
    }

    private static MessageBillingMode mode(java.util.List<String> modes) {
        return modes.isEmpty() || modes.get(0) == null
                ? null
                : MessageBillingMode.valueOf(modes.get(0));
    }

    @Transactional(readOnly = true)
    public Status status(String orgId) {
        MessageBillingMode wa = mode(whatsappConfigs.billingModes(orgId));
        MessageBillingMode sms = mode(smsConfigs.billingModes(orgId));
        AgencyPlan.Effective plan = agencyPlan.fresh(orgId);
        Optional<MessageQuotaUsageEntity> u = usages.findByOrgIdAndPeriod(orgId, period());
        int used = u.map(MessageQuotaUsageEntity::getUsedUnits).orElse(0);
        int packs = u.map(MessageQuotaUsageEntity::getPackUnits).orElse(0);
        int included = plan.limits().messages(plan.seats());
        return new Status(
                period(),
                wa,
                sms,
                wa == MessageBillingMode.ATLAS || sms == MessageBillingMode.ATLAS,
                plan.paid() ? plan.plan() : null,
                plan.seats(),
                included,
                packs,
                used,
                Math.max(0, included + packs - used),
                SMS_UNITS,
                PACK_UNITS,
                PACK_PRICE_HT_CENTS);
    }
}
