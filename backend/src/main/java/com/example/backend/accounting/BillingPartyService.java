package com.example.backend.accounting;

import com.example.backend.accounting.FeeRequestDtos.PartyInput;
import com.example.backend.accounting.FeeRequestDtos.PartyView;
import com.example.backend.util.TenantContext;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Clients facturés de l'agence (EX-CPT-006). */
@Service
public class BillingPartyService {

    private final BillingPartyRepository parties;

    public BillingPartyService(BillingPartyRepository parties) {
        this.parties = parties;
    }

    @Transactional(readOnly = true)
    public List<PartyView> search(String q) {
        String text = q == null ? "" : q.trim();
        return parties.findTop50ByLegalNameContainingIgnoreCaseOrderByLegalNameAsc(text).stream()
                .map(PartyView::of)
                .toList();
    }

    @Transactional
    public PartyView create(PartyInput in) {
        BillingParty p = new BillingParty();
        p.setOrgId(TenantContext.getOrgId());
        apply(p, in);
        return PartyView.of(parties.save(p));
    }

    @Transactional
    public PartyView update(Long id, PartyInput in) {
        BillingParty p =
                parties.findById(id)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Client facturé introuvable."));
        apply(p, in);
        return PartyView.of(p);
    }

    BillingParty require(Long id) {
        return parties.findById(id)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "BILLING_PARTY_UNKNOWN: client facturé introuvable."));
    }

    private static void apply(BillingParty p, PartyInput in) {
        if (in == null || in.kind() == null) {
            throw bad("BILLING_PARTY_KIND_REQUIRED: personne ou entreprise ?");
        }
        if (blank(in.legalName())) {
            throw bad("LEGAL_NAME_REQUIRED: nom légal manquant.");
        }
        String ice = digits(in.ice());
        if (in.kind() == BillingPartyKind.COMPANY && (ice == null || !ice.matches("\\d{15}"))) {
            throw bad("ICE_REQUIRED: l'ICE d'une entreprise compte 15 chiffres.");
        }
        if (ice != null && !ice.matches("\\d{15}")) {
            throw bad("ICE_INVALID: l'ICE compte 15 chiffres.");
        }
        String taxId = digits(in.taxId());
        if (taxId != null && !taxId.matches("\\d{1,20}")) {
            throw bad("TAX_ID_INVALID: l'identifiant fiscal ne compte que des chiffres.");
        }
        String country = blank(in.country()) ? "MA" : in.country().trim().toUpperCase(Locale.ROOT);
        if (!country.matches("[A-Z]{2}")) {
            throw bad("COUNTRY_INVALID: code pays à deux lettres attendu.");
        }
        p.setKind(in.kind());
        p.setLegalName(in.legalName().trim());
        p.setAddressLine(trim(in.addressLine()));
        p.setCity(trim(in.city()));
        p.setCountry(country);
        p.setIce(ice);
        p.setTaxId(taxId);
        p.setRcNumber(trim(in.rcNumber()));
        p.setRcCourt(trim(in.rcCourt()));
        p.setEmail(trim(in.email()));
        p.setPhone(trim(in.phone()));
    }

    private static String digits(String s) {
        return blank(s) ? null : s.replaceAll("\\s", "");
    }

    private static String trim(String s) {
        return blank(s) ? null : s.trim();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static ResponseStatusException bad(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
