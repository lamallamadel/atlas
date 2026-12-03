package com.example.backend.billing;

import com.example.backend.branding.AgencyBrand;
import com.example.backend.branding.AgencyBrandService;
import com.example.backend.closing.MontantEnLettres;
import com.example.backend.repository.OrganizationRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Émission et rendu des factures d'abonnement : numéro continu par année, lignes figées à
 * l'émission (un changement de prix n'altère jamais une facture émise), client tel qu'il est ce
 * jour-là (nom, adresse, ICE). Rendu HTML imprimable, aux couleurs d'Atlas.
 */
@Service
public class InvoiceService {

    static final String MISSING = "[à compléter]";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final AgencyInvoiceRepository invoices;
    private final AgencyInvoiceCounterRepository counters;
    private final OrganizationRepository organizations;
    private final AgencyBrandService brands;
    private final BillingSettings settings;
    private final ObjectMapper json = new ObjectMapper();

    public InvoiceService(
            AgencyInvoiceRepository invoices,
            AgencyInvoiceCounterRepository counters,
            OrganizationRepository organizations,
            AgencyBrandService brands,
            BillingSettings settings) {
        this.invoices = invoices;
        this.counters = counters;
        this.organizations = organizations;
        this.brands = brands;
        this.settings = settings;
    }

    @Transactional
    public AgencyInvoiceEntity issue(
            String orgId,
            Pricing.Quote quote,
            PaymentMethod method,
            LocalDateTime periodStart,
            LocalDateTime dueAt,
            LocalDateTime now) {
        AgencyInvoiceEntity i = new AgencyInvoiceEntity();
        i.setOrgId(orgId);
        i.setNumber(nextNumber(now.getYear()));
        i.setStatus(InvoiceStatus.OPEN);
        i.setPlan(quote.plan());
        i.setBillingPeriod(quote.period());
        i.setExtraUsers(quote.extraUsers());
        i.setPeriodStart(periodStart);
        i.setPeriodEnd(periodStart.plusMonths(quote.period().months()));
        i.setAmountHtCents(quote.htCents());
        i.setTvaCents(quote.tvaCents());
        i.setAmountTtcCents(quote.ttcCents());
        i.setPaymentMethod(method);
        i.setIssuedAt(now);
        i.setDueAt(dueAt);
        i.setLinesJson(write(quote.lines()));
        AgencyBrand brand = brands.brand(orgId).orElse(null);
        i.setCustomerName(brand != null ? brand.name() : orgId);
        i.setCustomerAddress(brand != null ? brand.location() : null);
        organizations
                .findByOrgId(orgId)
                .map(com.example.backend.entity.OrganizationEntity::getVerificationIce)
                .filter(v -> !v.isBlank())
                .ifPresent(i::setCustomerIce);
        return invoices.save(i);
    }

    /** ATL-2026-00001 : numérotation continue, sans trou, verrouillée par année. */
    String nextNumber(int year) {
        AgencyInvoiceCounterEntity counter =
                counters.lockYear(year)
                        .orElseGet(
                                () -> {
                                    try {
                                        counters.saveAndFlush(new AgencyInvoiceCounterEntity(year));
                                    } catch (DataIntegrityViolationException e) {
                                        // Créé au même instant par une autre émission.
                                    }
                                    return counters.lockYear(year).orElseThrow();
                                });
        return String.format("ATL-%d-%05d", year, counter.next());
    }

    public List<Pricing.Line> lines(AgencyInvoiceEntity i) {
        try {
            return json.readValue(i.getLinesJson(), new TypeReference<List<Pricing.Line>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Lignes de facture illisibles : " + i.getNumber(), e);
        }
    }

    private String write(List<Pricing.Line> lines) {
        try {
            return json.writeValueAsString(lines);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Facture imprimable (HTML autonome). */
    public String html(AgencyInvoiceEntity i) {
        BillingSettings.Seller s = settings.seller();
        BillingSettings.Bank bank = settings.bank();
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html><html lang=\"fr\"><head><meta charset=\"utf-8\"><title>Facture ")
                .append(esc(i.getNumber()))
                .append("</title><style>")
                .append(
                        "@page{size:A4;margin:14mm}"
                                + "body{font-family:Arial,Helvetica,sans-serif;color:#1f1d1a;max-width:760px;"
                                + "margin:24px auto;line-height:1.5;font-size:14px}"
                                + "header{display:flex;justify-content:space-between;gap:24px;"
                                + "padding-bottom:16px;border-bottom:1px solid #d9d4ca}"
                                + ".brand{font-size:20px;font-weight:bold}"
                                + ".muted{color:#57534c;font-size:12px}"
                                + "h1{font-size:22px;margin:24px 0 4px}"
                                + ".parties{display:grid;grid-template-columns:1fr 1fr;gap:24px;margin:20px 0}"
                                + ".parties h2{font-size:12px;text-transform:uppercase;letter-spacing:.06em;"
                                + "color:#57534c;margin:0 0 6px}"
                                + "table{width:100%;border-collapse:collapse;margin:16px 0}"
                                + "th,td{padding:8px;border-bottom:1px solid #e3ded5;text-align:left}"
                                + "th{font-size:12px;color:#57534c;font-weight:normal}"
                                + "td.n,th.n{text-align:right;white-space:nowrap}"
                                + ".totals td{border:none;padding:4px 8px}"
                                + ".totals tr:last-child td{font-weight:bold;font-size:16px;"
                                + "border-top:2px solid #1f1d1a}"
                                + ".box{border:1px solid #d9d4ca;border-radius:6px;padding:12px 16px;margin-top:16px}"
                                + ".paid{color:#1b6b36;font-weight:bold}"
                                + "mark{background:#fcefe6}")
                .append(
                        "</style></head><body><header><div><div class=\"brand\">Atlas Immobilier</div>")
                .append("<div class=\"muted\">")
                .append(field(s.name()))
                .append("<br>")
                .append(field(s.address()))
                .append("</div></div><div class=\"muted\" style=\"text-align:right\">ICE : ")
                .append(field(s.ice()))
                .append("<br>RC : ")
                .append(field(s.rc()))
                .append("<br>IF : ")
                .append(field(s.taxId()));
        if (s.email() != null) {
            h.append("<br>").append(esc(s.email()));
        }
        h.append("</div></header><h1>Facture ")
                .append(esc(i.getNumber()))
                .append("</h1><div class=\"muted\">Émise le ")
                .append(day(i.getIssuedAt()))
                .append(" · Échéance le ")
                .append(day(i.getDueAt()))
                .append(" · Période du ")
                .append(day(i.getPeriodStart()))
                .append(" au ")
                .append(day(i.getPeriodEnd().minusDays(1)))
                .append("</div><div class=\"parties\"><div><h2>Client</h2><strong>")
                .append(esc(i.getCustomerName()))
                .append("</strong>");
        if (i.getCustomerAddress() != null) {
            h.append("<br>").append(esc(i.getCustomerAddress()));
        }
        h.append("<br>ICE : ")
                .append(field(i.getCustomerIce()))
                .append("</div><div><h2>Règlement</h2>")
                .append(
                        i.getPaymentMethod() == PaymentMethod.CARD
                                ? "Carte bancaire"
                                : "Virement bancaire")
                .append(
                        "</div></div><table><thead><tr><th>Désignation</th><th class=\"n\">Qté</th>")
                .append(
                        "<th class=\"n\">Prix unitaire HT</th><th class=\"n\">Total HT</th></tr></thead><tbody>");
        for (Pricing.Line l : lines(i)) {
            h.append("<tr><td>")
                    .append(esc(l.label()))
                    .append("</td><td class=\"n\">")
                    .append(l.quantity())
                    .append("</td><td class=\"n\">")
                    .append(money(l.unitCents()))
                    .append("</td><td class=\"n\">")
                    .append(money(l.totalCents()))
                    .append("</td></tr>");
        }
        h.append("</tbody></table><table class=\"totals\" style=\"width:auto;margin-left:auto\">")
                .append("<tr><td>Total HT</td><td class=\"n\">")
                .append(money(i.getAmountHtCents()))
                .append("</td></tr><tr><td>TVA ")
                .append(Plan.TVA_PERCENT)
                .append(" %</td><td class=\"n\">")
                .append(money(i.getTvaCents()))
                .append("</td></tr><tr><td>Total TTC</td><td class=\"n\">")
                .append(money(i.getAmountTtcCents()))
                .append("</td></tr></table><p>Arrêtée la présente facture à la somme de ")
                .append(esc(inWords(i.getAmountTtcCents())))
                .append(" TTC.</p>");
        if (i.getStatus() == InvoiceStatus.PAID) {
            h.append("<p class=\"paid\">Payée le ")
                    .append(day(i.getPaidAt()))
                    .append(
                            i.getPaymentMethod() == PaymentMethod.CARD
                                    ? " par carte"
                                    : " par virement");
            if (i.getPaymentReference() != null) {
                h.append(" (réf. ").append(esc(i.getPaymentReference())).append(")");
            }
            h.append(".</p>");
        } else if (i.getStatus() == InvoiceStatus.VOID) {
            h.append("<p class=\"muted\">Facture annulée.</p>");
        } else if (i.getPaymentMethod() == PaymentMethod.TRANSFER) {
            h.append("<div class=\"box\"><strong>Virement à effectuer avant le ")
                    .append(day(i.getDueAt()))
                    .append("</strong><br>Bénéficiaire : ")
                    .append(field(bank.holder()))
                    .append("<br>Banque : ")
                    .append(field(bank.bankName()))
                    .append("<br>RIB : ")
                    .append(field(bank.rib()));
            if (bank.swift() != null) {
                h.append("<br>SWIFT : ").append(esc(bank.swift()));
            }
            h.append("<br>Motif du virement : <strong>")
                    .append(esc(i.getNumber()))
                    .append("</strong></div>");
        }
        return h.append("</body></html>").toString();
    }

    /** « 1 548,00 MAD » */
    public static String money(long cents) {
        NumberFormat f = NumberFormat.getNumberInstance(Locale.FRANCE);
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return f.format(cents / 100.0).replace('\u202f', '\u00a0') + "\u00a0MAD";
    }

    /** « mille cinq cent quarante-huit dirhams » (et les centimes s'il y en a). */
    static String inWords(long cents) {
        long dirhams = cents / 100;
        long centimes = cents % 100;
        String words = MontantEnLettres.of(dirhams) + (dirhams > 1 ? " dirhams" : " dirham");
        if (centimes > 0) {
            words +=
                    " et "
                            + MontantEnLettres.of(centimes)
                            + (centimes > 1 ? " centimes" : " centime");
        }
        return words;
    }

    private static String day(LocalDateTime t) {
        return t == null ? "" : t.format(DAY);
    }

    private static String field(String v) {
        return v == null ? "<mark>" + MISSING + "</mark>" : esc(v);
    }

    static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
