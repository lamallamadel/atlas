package com.example.backend.referral;

import com.example.backend.billing.BillingPeriod;
import com.example.backend.billing.Plan;
import com.example.backend.billing.Pricing;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mois offerts du parrainage client sur les factures de l'agence qui parraine (R-PAR-06) : une
 * ligne négative « Mois offert, parrainage de &lt;agence&gt; » par mois, d'un mois du palier au
 * prix que l'agence paie (prix fondateur et remise annuelle compris, sans les utilisateurs en
 * plus), au plus un par mois de la période facturée et {@code atlas.referral.credit-cap} sur 12
 * mois glissants. Appelé par la facturation ; ne dépend d'aucun autre service du parrainage.
 */
@Service
public class ReferralCreditService {

    /** Devis ajusté et récompenses à marquer appliquées une fois la facture émise. */
    public record Applied(Pricing.Quote quote, List<Long> rewardIds, List<Long> amountsHtCents) {
        public boolean isEmpty() {
            return rewardIds.isEmpty();
        }
    }

    /** Mois offerts acquis, en attente d'une facture. */
    public record Pending(int count, int appliedLast12Months, int cap) {
        public boolean capReached() {
            return appliedLast12Months >= cap;
        }
    }

    private final ReferralPartnerRepository partners;
    private final ReferralRewardRepository rewards;
    private final ReferralAttributionRepository attributions;
    private final OrganizationRepository organizations;
    private final ReferralSettings settings;
    private final Clock clock;

    public ReferralCreditService(
            ReferralPartnerRepository partners,
            ReferralRewardRepository rewards,
            ReferralAttributionRepository attributions,
            OrganizationRepository organizations,
            ReferralSettings settings,
            Optional<Clock> clock) {
        this.partners = partners;
        this.rewards = rewards;
        this.attributions = attributions;
        this.organizations = organizations;
        this.settings = settings;
        this.clock = clock.orElse(Clock.systemDefaultZone());
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /**
     * Montant d'un mois offert : un mois de l'abonnement au prix payé, pour tous ses utilisateurs
     * (grille par utilisateur du 2026-12-29 : il n'y a plus d'utilisateurs « en plus »).
     */
    public static long monthCreditCents(
            Plan plan, BillingPeriod period, int seats, boolean founder) {
        return Pricing.quote(plan, period, Math.max(1, seats), founder).monthlyHtCents();
    }

    @Transactional(readOnly = true)
    public Pending pending(String orgId) {
        return partners.findByOrgId(orgId)
                .map(
                        p ->
                                new Pending(
                                        acquired(p.getId()).size(),
                                        appliedSince(p.getId(), now().minusMonths(12)),
                                        settings.creditCap()))
                .orElse(new Pending(0, 0, settings.creditCap()));
    }

    /**
     * Ajoute au devis de la prochaine facture les mois offerts qui peuvent s'appliquer. Rien n'est
     * écrit : {@link #markApplied} le fait une fois la facture émise.
     */
    @Transactional(readOnly = true)
    public Applied forInvoice(String orgId, Pricing.Quote quote) {
        Optional<ReferralPartnerEntity> partner = partners.findByOrgId(orgId);
        if (partner.isEmpty() || quote.plan() == null) {
            return new Applied(quote, List.of(), List.of());
        }
        List<ReferralRewardEntity> waiting = acquired(partner.get().getId());
        int room =
                settings.creditCap() - appliedSince(partner.get().getId(), now().minusMonths(12));
        int n = Math.min(waiting.size(), Math.min(quote.period().months(), Math.max(0, room)));
        if (n == 0) {
            return new Applied(quote, List.of(), List.of());
        }
        long amount =
                monthCreditCents(quote.plan(), quote.period(), quote.seats(), quote.founder());
        List<Pricing.Line> lines = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        List<Long> amounts = new ArrayList<>();
        for (ReferralRewardEntity r : waiting.subList(0, n)) {
            lines.add(creditLine(r, amount));
            ids.add(r.getId());
            amounts.add(amount);
        }
        return new Applied(Pricing.withLines(quote, lines), ids, amounts);
    }

    /**
     * Paiement par carte : mois offerts déjà crédités sur le solde client Stripe (appliqués, sans
     * facture Atlas) que la facture payée qui arrive consomme. Ils entrent dans son devis comme sur
     * une facture par virement, au montant retenu quand ils ont été crédités.
     */
    @Transactional(readOnly = true)
    public Applied creditedAwaitingInvoice(String orgId, Pricing.Quote quote) {
        Optional<ReferralPartnerEntity> partner = partners.findByOrgId(orgId);
        if (partner.isEmpty()) {
            return new Applied(quote, List.of(), List.of());
        }
        List<Pricing.Line> lines = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        List<Long> amounts = new ArrayList<>();
        for (ReferralRewardEntity r :
                rewards.findByPartnerIdAndTypeAndStatusOrderByAcquiredAtAsc(
                        partner.get().getId(),
                        Referral.RewardType.AVOIR,
                        Referral.RewardStatus.VERSEE)) {
            if (r.getInvoiceId() == null && r.getAmountHtCents() > 0) {
                lines.add(creditLine(r, r.getAmountHtCents()));
                ids.add(r.getId());
                amounts.add(r.getAmountHtCents());
            }
        }
        return new Applied(Pricing.withLines(quote, lines), ids, amounts);
    }

    /** Facture Atlas émise pour des mois offerts crédités sur Stripe : elle les porte. */
    @Transactional
    public void attachInvoice(Applied applied, Long invoiceId) {
        if (applied == null || applied.isEmpty()) {
            return;
        }
        for (Long id : applied.rewardIds()) {
            rewards.findById(id)
                    .ifPresent(
                            r -> {
                                r.setInvoiceId(invoiceId);
                                rewards.save(r);
                            });
        }
    }

    private Pricing.Line creditLine(ReferralRewardEntity r, long amount) {
        return new Pricing.Line(
                "Mois offert, parrainage de " + refereeName(r.getAttributionId()),
                1,
                -amount,
                -amount);
    }

    /**
     * Facture émise : les mois offerts qu'elle porte sont appliqués. {@code invoiceId} nul : mois
     * crédités sur le solde Stripe, rattachés plus tard par {@link #attachInvoice}.
     */
    @Transactional
    public void markApplied(Applied applied, Long invoiceId) {
        if (applied == null || applied.isEmpty()) {
            return;
        }
        LocalDateTime now = now();
        for (int i = 0; i < applied.rewardIds().size(); i++) {
            long amount = applied.amountsHtCents().get(i);
            rewards.findById(applied.rewardIds().get(i))
                    .ifPresent(
                            r -> {
                                r.setStatus(Referral.RewardStatus.VERSEE);
                                r.setInvoiceId(invoiceId);
                                r.setAppliedAt(now);
                                r.setAmountHtCents(amount);
                                rewards.save(r);
                            });
        }
    }

    /** Facture annulée avant paiement (changement d'offre, résiliation) : mois offerts rendus. */
    @Transactional
    public void release(Long invoiceId) {
        for (ReferralRewardEntity r : rewards.findByInvoiceId(invoiceId)) {
            if (r.getStatus() == Referral.RewardStatus.VERSEE) {
                r.setStatus(Referral.RewardStatus.ACQUISE);
                r.setInvoiceId(null);
                r.setAppliedAt(null);
                rewards.save(r);
            }
        }
    }

    private List<ReferralRewardEntity> acquired(Long partnerId) {
        return rewards.findByPartnerIdAndTypeAndStatusOrderByAcquiredAtAsc(
                partnerId, Referral.RewardType.AVOIR, Referral.RewardStatus.ACQUISE);
    }

    private int appliedSince(Long partnerId, LocalDateTime since) {
        return (int)
                rewards
                        .findByPartnerIdAndTypeAndStatusOrderByAcquiredAtAsc(
                                partnerId, Referral.RewardType.AVOIR, Referral.RewardStatus.VERSEE)
                        .stream()
                        .filter(r -> r.getAppliedAt() != null && r.getAppliedAt().isAfter(since))
                        .count();
    }

    private String refereeName(Long attributionId) {
        return attributions
                .findById(attributionId)
                .map(
                        a ->
                                Optional.ofNullable(a.getReferredOrgId())
                                        .flatMap(organizations::findByOrgId)
                                        .map(OrganizationEntity::getDisplayName)
                                        .filter(n -> !n.isBlank())
                                        .orElse(
                                                a.getLeadName() != null
                                                        ? a.getLeadName()
                                                        : "une agence"))
                .orElse("une agence");
    }
}
