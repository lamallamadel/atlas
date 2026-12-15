package com.example.backend.referral;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Règles du programme de parrainage (SF-14), réglables au déploiement. Les valeurs par défaut sont
 * les recommandations du plan de module, en attente de validation (décisions D-PAR-01 à D-PAR-11).
 * Module désactivé par défaut : sans {@code atlas.referral.enabled=true}, ses routes répondent 404
 * et les pages publiques n'existent pas.
 */
@Component
public class ReferralSettings {

    /** Une règle affichée dans l'onglet Règles du back-office. */
    public record Rule(String key, String label, String value) {}

    private volatile boolean enabled;
    private final int linkDays;
    private final int refereeTrialDays;
    private final int creditCap;
    private final long payoutThresholdCents;
    private final int clawbackDays;
    private final int claimDays;
    private final int annualQualifyDays;
    private final int monthlyQualifyPayments;
    private final int oldCodeDays;
    private final int abandonDays;
    private final int tvaPercentSociete;
    private final int tvaPercentAutoEntrepreneur;
    private final Set<String> publicMailDomains;
    private final String publicBaseUrl;

    public ReferralSettings(
            @Value("${atlas.referral.enabled:false}") boolean enabled,
            @Value("${atlas.referral.link-days:90}") int linkDays,
            @Value("${atlas.referral.referee-trial-days:30}") int refereeTrialDays,
            @Value("${atlas.referral.credit-cap:12}") int creditCap,
            @Value("${atlas.referral.payout-threshold-cents:100000}") long payoutThresholdCents,
            @Value("${atlas.referral.clawback-days:90}") int clawbackDays,
            @Value("${atlas.referral.claim-days:30}") int claimDays,
            @Value("${atlas.referral.annual-qualify-days:60}") int annualQualifyDays,
            @Value("${atlas.referral.monthly-qualify-payments:2}") int monthlyQualifyPayments,
            @Value("${atlas.referral.old-code-days:30}") int oldCodeDays,
            @Value("${atlas.referral.abandon-days:180}") int abandonDays,
            @Value("${atlas.referral.payout-tva-percent.societe:20}") int tvaPercentSociete,
            @Value("${atlas.referral.payout-tva-percent.auto-entrepreneur:0}")
                    int tvaPercentAutoEntrepreneur,
            @Value(
                            "${atlas.referral.public-mail-domains:gmail.com,googlemail.com,yahoo.com,yahoo.fr,hotmail.com,hotmail.fr,outlook.com,outlook.fr,live.com,live.fr,msn.com,icloud.com,me.com,aol.com,gmx.com,gmx.fr,proton.me,protonmail.com,menara.ma}")
                    String publicMailDomains,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl) {
        this.enabled = enabled;
        this.linkDays = linkDays;
        this.refereeTrialDays = refereeTrialDays;
        this.creditCap = creditCap;
        this.payoutThresholdCents = payoutThresholdCents;
        this.clawbackDays = clawbackDays;
        this.claimDays = claimDays;
        this.annualQualifyDays = annualQualifyDays;
        this.monthlyQualifyPayments = monthlyQualifyPayments;
        this.oldCodeDays = oldCodeDays;
        this.abandonDays = abandonDays;
        this.tvaPercentSociete = tvaPercentSociete;
        this.tvaPercentAutoEntrepreneur = tvaPercentAutoEntrepreneur;
        this.publicMailDomains =
                Arrays.stream(publicMailDomains.split(","))
                        .map(d -> d.trim().toLowerCase(Locale.ROOT))
                        .filter(d -> !d.isEmpty())
                        .collect(Collectors.toUnmodifiableSet());
        this.publicBaseUrl =
                publicBaseUrl.endsWith("/")
                        ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1)
                        : publicBaseUrl;
    }

    public boolean enabled() {
        return enabled;
    }

    /** Pour les tests : le module s'ouvre et se ferme sans redémarrer. */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int linkDays() {
        return linkDays;
    }

    public int refereeTrialDays() {
        return refereeTrialDays;
    }

    public int creditCap() {
        return creditCap;
    }

    public long payoutThresholdCents() {
        return payoutThresholdCents;
    }

    public int clawbackDays() {
        return clawbackDays;
    }

    public int claimDays() {
        return claimDays;
    }

    public int annualQualifyDays() {
        return annualQualifyDays;
    }

    public int monthlyQualifyPayments() {
        return monthlyQualifyPayments;
    }

    public int oldCodeDays() {
        return oldCodeDays;
    }

    public int abandonDays() {
        return abandonDays;
    }

    public int tvaPercent(Referral.LegalStatus status) {
        return status == Referral.LegalStatus.AUTO_ENTREPRENEUR
                ? tvaPercentAutoEntrepreneur
                : tvaPercentSociete;
    }

    public boolean isPublicMailDomain(String domain) {
        return domain != null && publicMailDomains.contains(domain.toLowerCase(Locale.ROOT));
    }

    public String publicBaseUrl() {
        return publicBaseUrl;
    }

    /** Lien à partager : {@code https://<domaine>/biz?ref=CODE}. */
    public String link(String code) {
        return publicBaseUrl + "/biz?ref=" + code;
    }

    public List<Rule> rules() {
        return List.of(
                new Rule("link-days", "Durée de conservation du lien", linkDays + " jours"),
                new Rule(
                        "referee-trial-days",
                        "Essai de l'agence filleule",
                        refereeTrialDays + " jours"),
                new Rule(
                        "monthly-qualify-payments",
                        "Qualification (paiement mensuel)",
                        monthlyQualifyPayments + " mensualités payées"),
                new Rule(
                        "annual-qualify-days",
                        "Qualification (paiement annuel)",
                        "année payée puis " + annualQualifyDays + " jours"),
                new Rule(
                        "credit-cap",
                        "Plafond des mois offerts",
                        creditCap + " sur 12 mois glissants"),
                new Rule(
                        "payout-threshold",
                        "Seuil de versement des primes",
                        (payoutThresholdCents / 100) + " MAD HT cumulés"),
                new Rule("clawback-days", "Délai de reprise", clawbackDays + " jours"),
                new Rule(
                        "claim-days",
                        "Délai de réclamation après création de l'agence",
                        claimDays + " jours"),
                new Rule(
                        "abandon-days",
                        "Attribution annulée sans agence créée après",
                        abandonDays + " jours"),
                new Rule(
                        "old-code-days",
                        "Ancien code valable après changement",
                        oldCodeDays + " jours"));
    }
}
