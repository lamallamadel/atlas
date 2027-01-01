package com.example.backend.dossierfinance;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DossierArchive;
import com.example.backend.security.DossierScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.SQLRestriction;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Financement d'un acquéreur ou solvabilité d'un locataire (V270, SF-03 EX-CRM-064 à 069). Données
 * personnelles financières : une ligne au plus par dossier, dans une table à part que rien d'autre
 * que ce paquet ne lit (vérifié par {@code DossierFinanceIsolationTest}).
 */
@Entity
@Table(name = "dossier_finance")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@EntityListeners(AuditingEntityListener.class)
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
@SQLRestriction(DossierArchive.CHILD)
public class DossierFinanceEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dossier_id", nullable = false, updatable = false)
    private Long dossierId;

    @Column(name = "down_payment", precision = 14, scale = 2)
    private BigDecimal downPayment;

    @Column(name = "loan_amount", precision = 14, scale = 2)
    private BigDecimal loanAmount;

    @Column(name = "bank_agreement", length = 16)
    private String bankAgreement;

    @Column(name = "employment_status", length = 32)
    private String employmentStatus;

    @Column(name = "occupation", length = 80)
    private String occupation;

    @Column(name = "monthly_net_income", precision = 14, scale = 2)
    private BigDecimal monthlyNetIncome;

    @Column(name = "updated_by_name", length = 255)
    private String updatedByName;

    protected DossierFinanceEntity() {}

    public DossierFinanceEntity(String orgId, Long dossierId) {
        setOrgId(orgId);
        this.dossierId = dossierId;
    }

    public Long getId() {
        return id;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public BigDecimal getDownPayment() {
        return downPayment;
    }

    public void setDownPayment(BigDecimal downPayment) {
        this.downPayment = downPayment;
    }

    public BigDecimal getLoanAmount() {
        return loanAmount;
    }

    public void setLoanAmount(BigDecimal loanAmount) {
        this.loanAmount = loanAmount;
    }

    public String getBankAgreement() {
        return bankAgreement;
    }

    public void setBankAgreement(String bankAgreement) {
        this.bankAgreement = bankAgreement;
    }

    public String getEmploymentStatus() {
        return employmentStatus;
    }

    public void setEmploymentStatus(String employmentStatus) {
        this.employmentStatus = employmentStatus;
    }

    public String getOccupation() {
        return occupation;
    }

    public void setOccupation(String occupation) {
        this.occupation = occupation;
    }

    public BigDecimal getMonthlyNetIncome() {
        return monthlyNetIncome;
    }

    public void setMonthlyNetIncome(BigDecimal monthlyNetIncome) {
        this.monthlyNetIncome = monthlyNetIncome;
    }

    public String getUpdatedByName() {
        return updatedByName;
    }

    public void setUpdatedByName(String updatedByName) {
        this.updatedByName = updatedByName;
    }
}
