package com.example.backend.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Dernier numéro de facture attribué dans l'année (verrouillé à chaque émission). */
@Entity
@Table(name = "agency_invoice_counter")
public class AgencyInvoiceCounterEntity {

    @Id
    @Column(name = "invoice_year")
    private Integer year;

    @Column(name = "last_value", nullable = false)
    private int lastValue;

    protected AgencyInvoiceCounterEntity() {}

    public AgencyInvoiceCounterEntity(int year) {
        this.year = year;
    }

    public Integer getYear() {
        return year;
    }

    public int next() {
        return ++lastValue;
    }
}
