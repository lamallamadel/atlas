package com.example.backend.accounting;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DealScope;
import com.example.backend.security.DossierScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Contrat de gestion : ce que l'agence facture chaque mois au bailleur d'un compte de gestion (ADR
 * 0015). Un mois entamé est dû en entier ; la demande préparée reste modifiable avant validation.
 */
@Entity
@Table(name = "management_contract")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DealScope.ACCOUNT_CHILD,
        deduceAliasInjectionPoints = false)
public class ManagementContract extends BaseEntity {

    public enum FeeMode {
        PERCENT,
        FLAT
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false, updatable = false)
    private Long accountId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "fee_mode", nullable = false, length = 16)
    private FeeMode feeMode;

    @Column(name = "monthly_rent_cents")
    private Long monthlyRentCents;

    @Column(name = "fee_percent", precision = 5, scale = 2)
    private BigDecimal feePercent;

    @Column(name = "flat_fee_cents")
    private Long flatFeeCents;

    @Column(name = "tva_rate", nullable = false)
    private int tvaRate;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on")
    private LocalDate endsOn;

    /** Prochain mois à préparer (AAAA-MM). */
    @Column(name = "next_period", nullable = false, length = 7)
    private String nextPeriod;

    protected ManagementContract() {}

    ManagementContract(String orgId, Long accountId) {
        setOrgId(orgId);
        this.accountId = accountId;
    }

    void percent(long rentCents, BigDecimal percent) {
        feeMode = FeeMode.PERCENT;
        monthlyRentCents = rentCents;
        feePercent = percent;
        flatFeeCents = null;
    }

    void flat(long cents) {
        feeMode = FeeMode.FLAT;
        flatFeeCents = cents;
        monthlyRentCents = null;
        feePercent = null;
    }

    void terms(int rate, LocalDate from, LocalDate to) {
        tvaRate = rate;
        startsOn = from;
        endsOn = to;
    }

    void next(YearMonth month) {
        nextPeriod = month.toString();
    }

    /** Honoraires HT d'un mois, en centimes. */
    long monthlyFeeCents() {
        return feeMode == FeeMode.FLAT
                ? flatFeeCents
                : FeeAmounts.percentOf(monthlyRentCents, feePercent);
    }

    /** Prochain mois à préparer, ou {@code null} quand le contrat n'en a plus. */
    YearMonth nextMonth() {
        YearMonth next = YearMonth.parse(nextPeriod);
        return endsOn != null && next.isAfter(YearMonth.from(endsOn)) ? null : next;
    }

    public Long getId() {
        return id;
    }

    public Long getAccountId() {
        return accountId;
    }

    public FeeMode getFeeMode() {
        return feeMode;
    }

    public Long getMonthlyRentCents() {
        return monthlyRentCents;
    }

    public BigDecimal getFeePercent() {
        return feePercent;
    }

    public Long getFlatFeeCents() {
        return flatFeeCents;
    }

    public int getTvaRate() {
        return tvaRate;
    }

    public LocalDate getStartsOn() {
        return startsOn;
    }

    public LocalDate getEndsOn() {
        return endsOn;
    }
}
