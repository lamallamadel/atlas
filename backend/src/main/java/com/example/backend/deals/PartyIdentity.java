package com.example.backend.deals;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.PartiePrenanteEntity;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.LeadEntity;
import com.example.backend.people.PhoneNumbers;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Ce qu'une partie prenante saisie dit de la personne (ADR 0015). */
final class PartyIdentity {

    private PartyIdentity() {}

    static String nameOf(PartiePrenanteEntity party) {
        if (!blank(party.getName())) {
            return party.getName();
        }
        String full =
                Stream.of(party.getFirstName(), party.getLastName())
                        .filter(v -> !blank(v))
                        .collect(Collectors.joining(" "));
        return full.isEmpty() ? null : full;
    }

    /**
     * La personne du dossier : au moins un point commun et aucune contradiction. Un même téléphone
     * avec un autre nom est une autre personne (un conjoint, le plus souvent).
     */
    static boolean isMainPerson(Dossier dossier, PartiePrenanteEntity party, String name) {
        int phone = compare(phone(party.getPhone()), phone(dossier.getLeadPhone()));
        int email = compare(text(party.getEmail()), text(dossier.getLeadEmail()));
        int called = compare(text(name), text(dossier.getLeadName()));
        return phone >= 0 && email >= 0 && called >= 0 && phone + email + called > 0;
    }

    static void complete(LeadEntity lead, PartiePrenanteEntity party, String name) {
        fill(lead.getName(), name, lead::setName);
        fill(lead.getFirstName(), party.getFirstName(), lead::setFirstName);
        fill(lead.getLastName(), party.getLastName(), lead::setLastName);
        fill(lead.getPhone(), party.getPhone(), lead::setPhone);
        fill(lead.getEmail(), party.getEmail(), lead::setEmail);
        fill(lead.getAddress(), party.getAddress(), lead::setAddress);
    }

    static void complete(ContactEntity contact, PartiePrenanteEntity party, String name) {
        fill(contact.getDisplayName(), name, contact::setDisplayName);
        fill(contact.getFirstName(), cut(party.getFirstName()), contact::setFirstName);
        fill(contact.getLastName(), cut(party.getLastName()), contact::setLastName);
        fill(contact.getPhone(), party.getPhone(), contact::setPhone);
        fill(contact.getEmail(), party.getEmail(), contact::setEmail);
        fill(contact.getAddress(), party.getAddress(), contact::setAddress);
    }

    static String cut(String value) {
        return value == null || value.length() <= 120 ? value : value.substring(0, 120);
    }

    static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static void fill(String known, String given, Consumer<String> set) {
        if (blank(known) && !blank(given)) {
            set.accept(given);
        }
    }

    /** 1 : identiques ; 0 : l'un des deux manque ; -1 : différents. */
    private static int compare(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        return Objects.equals(a, b) ? 1 : -1;
    }

    private static String phone(String value) {
        String key = PhoneNumbers.key(value);
        return key == null ? "" : key;
    }

    private static String text(String value) {
        return value == null ? "" : value.strip().toLowerCase(java.util.Locale.ROOT);
    }
}
