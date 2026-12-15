package com.example.backend.billing;

import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Réglages de la facturation : durées, identité d'Atlas sur les factures, coordonnées bancaires
 * pour le virement, clés Stripe. Sans RIB, le virement n'est pas proposé ; sans clé Stripe, la
 * carte non plus : rien n'est affiché comme disponible s'il ne l'est pas.
 */
@Component
public class BillingSettings {

    public record Seller(
            String name, String address, String ice, String rc, String taxId, String email) {}

    public record Bank(String holder, String bankName, String rib, String swift) {
        public boolean configured() {
            return rib != null && !rib.isBlank() && holder != null && !holder.isBlank();
        }
    }

    private final int trialDays;
    private final int graceDays;
    private final int renewalNoticeDays;
    private final List<String> complimentaryPrefixes;
    private final Seller seller;
    private final Bank bank;
    private final String stripeSecretKey;
    private final String stripeWebhookSecret;
    private final String stripeBaseUrl;
    private final String stripeCurrency;
    private final String publicBaseUrl;
    private volatile boolean founderOfferOpen;

    public BillingSettings(
            @Value("${atlas.billing.trial-days:14}") int trialDays,
            @Value("${atlas.billing.grace-days:7}") int graceDays,
            @Value("${atlas.billing.renewal-notice-days:10}") int renewalNoticeDays,
            @Value("${atlas.billing.complimentary-org-prefixes:DEMO-}")
                    String complimentaryPrefixes,
            @Value("${atlas.billing.seller.name:}") String sellerName,
            @Value("${atlas.billing.seller.address:}") String sellerAddress,
            @Value("${atlas.billing.seller.ice:}") String sellerIce,
            @Value("${atlas.billing.seller.rc:}") String sellerRc,
            @Value("${atlas.billing.seller.tax-id:}") String sellerTaxId,
            @Value("${atlas.billing.seller.email:}") String sellerEmail,
            @Value("${atlas.billing.bank.holder:}") String bankHolder,
            @Value("${atlas.billing.bank.name:}") String bankName,
            @Value("${atlas.billing.bank.rib:}") String bankRib,
            @Value("${atlas.billing.bank.swift:}") String bankSwift,
            @Value("${atlas.billing.stripe.secret-key:${STRIPE_SECRET_KEY:}}")
                    String stripeSecretKey,
            @Value("${atlas.billing.stripe.webhook-secret:${STRIPE_WEBHOOK_SECRET:}}")
                    String stripeWebhookSecret,
            @Value("${atlas.billing.stripe.base-url:https://api.stripe.com}") String stripeBaseUrl,
            @Value("${atlas.billing.stripe.currency:mad}") String stripeCurrency,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl,
            @Value("${atlas.billing.founder-offer.enabled:true}") boolean founderOfferOpen) {
        this.trialDays = trialDays;
        this.graceDays = graceDays;
        this.renewalNoticeDays = renewalNoticeDays;
        this.complimentaryPrefixes =
                Arrays.stream(complimentaryPrefixes.split(","))
                        .map(String::trim)
                        .filter(p -> !p.isEmpty())
                        .toList();
        this.seller =
                new Seller(
                        blank(sellerName),
                        blank(sellerAddress),
                        blank(sellerIce),
                        blank(sellerRc),
                        blank(sellerTaxId),
                        blank(sellerEmail));
        this.bank = new Bank(blank(bankHolder), blank(bankName), blank(bankRib), blank(bankSwift));
        this.stripeSecretKey = blank(stripeSecretKey);
        this.stripeWebhookSecret = blank(stripeWebhookSecret);
        this.stripeBaseUrl = stripeBaseUrl.replaceAll("/+$", "");
        this.stripeCurrency = stripeCurrency.toLowerCase(java.util.Locale.ROOT);
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
        this.founderOfferOpen = founderOfferOpen;
    }

    /** Offre fondateur ouverte : une agence qui choisit son offre maintenant y a droit. */
    public boolean founderOfferOpen() {
        return founderOfferOpen;
    }

    /** Pour les tests : ouvre ou ferme l'offre fondateur. */
    void setFounderOfferOpen(boolean open) {
        this.founderOfferOpen = open;
    }

    public int trialDays() {
        return trialDays;
    }

    public int graceDays() {
        return graceDays;
    }

    public int renewalNoticeDays() {
        return renewalNoticeDays;
    }

    public boolean isComplimentaryOrg(String orgId) {
        return orgId != null && complimentaryPrefixes.stream().anyMatch(orgId::startsWith);
    }

    public Seller seller() {
        return seller;
    }

    public Bank bank() {
        return bank;
    }

    public boolean cardAvailable() {
        return stripeSecretKey != null;
    }

    /** Sans ce secret, un paiement par carte n'est jamais confirmé à Atlas. */
    public boolean cardConfirmationReady() {
        return stripeWebhookSecret != null;
    }

    String stripeSecretKey() {
        return stripeSecretKey;
    }

    String stripeWebhookSecret() {
        return stripeWebhookSecret;
    }

    String stripeBaseUrl() {
        return stripeBaseUrl;
    }

    public String stripeCurrency() {
        return stripeCurrency;
    }

    public String publicBaseUrl() {
        return publicBaseUrl;
    }

    private static String blank(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
