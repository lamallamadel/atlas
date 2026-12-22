package com.example.backend.accounting.connector;

import java.time.LocalDate;
import java.util.List;

/**
 * Paramétrage lu dans le logiciel (EX-CPT-002) : taxes de vente en pourcentage, journaux de vente,
 * de banque et de caisse, articles vendables, et dates de clôture.
 */
public record AccountingSetup(
        List<Tax> taxes,
        List<Journal> journals,
        List<Product> products,
        LocalDate lockDate,
        LocalDate taxLockDate) {

    /** Taxe de vente ; {@code priceIncluded} : le montant saisi serait TTC (à éviter). */
    public record Tax(long id, String name, double rate, boolean priceIncluded) {}

    /** Journal ; {@code type} : {@code sale}, {@code bank} ou {@code cash}. */
    public record Journal(long id, String name, String code, String type) {}

    public record Product(long id, String name, String reference) {}

    public boolean hasTax(long id) {
        return taxes.stream().anyMatch(t -> t.id() == id);
    }

    public boolean hasJournal(long id, String type) {
        return journals.stream().anyMatch(j -> j.id() == id && j.type().equals(type));
    }

    public boolean hasProduct(long id) {
        return products.stream().anyMatch(p -> p.id() == id);
    }
}
