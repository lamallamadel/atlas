package com.example.backend.accounting;

import com.example.backend.accounting.connector.AccountingEndpoint;
import com.example.backend.accounting.connector.AccountingEndpoint.Transport;
import com.example.backend.accounting.connector.AccountingProbe;
import com.example.backend.entity.BaseEntity;
import com.example.backend.integrations.connections.IntegrationProvider;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Logiciel comptable relié par une agence (SF-25, EX-CPT-001), un seul actif par agence ; ceux
 * qu'il a remplacés restent, avec leurs factures, en lecture seule. L'état et la
 * clé d'API chiffrée sont ceux de la connexion d'agence du socle ({@code integration_connection},
 * produit {@code ACCOUNTING}) ; on garde ici l'adresse, la base, ce que la vérification a lu et le
 * paramétrage du logiciel.
 */
@Entity
@Table(name = "accounting_connection")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AccountingConnection extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "integration_connection_id", nullable = false)
    private Long integrationConnectionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 16)
    private IntegrationProvider provider;

    @Enumerated(EnumType.STRING)
    @Column(name = "transport", nullable = false, length = 16)
    private Transport transport;

    @Column(name = "base_url", nullable = false, length = 500)
    private String baseUrl;

    @Column(name = "database_name", length = 120)
    private String databaseName;

    @Column(name = "login", length = 255)
    private String login;

    @Column(name = "remote_user_id")
    private Long remoteUserId;

    @Column(name = "server_version", length = 40)
    private String serverVersion;

    @Column(name = "company_id")
    private Long companyId;

    @Column(name = "company_name", length = 255)
    private String companyName;

    @Column(name = "company_vat", length = 40)
    private String companyVat;

    @Column(name = "company_registry", length = 40)
    private String companyRegistry;

    /** Échéance de la clé d'API (Odoo : trois mois au plus) ; prévenir avant (EX-CPT-020). */
    @Column(name = "key_expires_on")
    private LocalDate keyExpiresOn;

    /** Dernier avertissement envoyé avant l'échéance de la clé (15 puis 3 jours). */
    @Column(name = "key_warned_days")
    private Integer keyWarnedDays;

    @Column(name = "lock_date")
    private LocalDate lockDate;

    @Column(name = "tax_lock_date")
    private LocalDate taxLockDate;

    /** Taxes, journaux et articles lus dans le logiciel ({@code AccountingSetup} en JSON). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "setup_json")
    private String setupJson;

    @Column(name = "setup_read_at")
    private LocalDateTime setupReadAt;

    /** Remplacé par un autre logiciel : ses factures ne se règlent plus depuis Atlas. */
    @Column(name = "replaced_at")
    private LocalDateTime replacedAt;

    /** L'agence tant que ce logiciel est le sien, vide ensuite : un seul actif par agence. */
    @Column(name = "active_org_id", length = 255)
    private String activeOrgId;

    protected AccountingConnection() {}

    public boolean isReplaced() {
        return replacedAt != null;
    }

    public void replace(LocalDateTime at) {
        this.replacedAt = at;
        this.activeOrgId = null;
    }

    /** L'agence revient à ce logiciel : il reprend ses factures et ses correspondances. */
    public void reactivate() {
        this.replacedAt = null;
        this.activeOrgId = getOrgId();
    }

    /** Nom montré à l'écran : la société, sinon l'adresse. */
    public String label() {
        return companyName == null || companyName.isBlank()
                ? baseUrl
                : companyName + " (" + baseUrl + ")";
    }

    /** Clé échue : les envois attendent une nouvelle clé, sans rien perdre (EX-CPT-020). */
    public boolean keyExpired(LocalDate today) {
        return keyExpiresOn != null && today.isAfter(keyExpiresOn);
    }

    public Integer getKeyWarnedDays() {
        return keyWarnedDays;
    }

    public void keyWarned(int days) {
        this.keyWarnedDays = days;
    }

    public AccountingConnection(String orgId, Long integrationConnectionId, IntegrationProvider p) {
        setOrgId(orgId);
        this.activeOrgId = orgId;
        this.integrationConnectionId = integrationConnectionId;
        this.provider = p;
    }

    /** Rattache à une autre ligne du socle (même logiciel, nouvelle connexion). */
    public void relinkTo(Long integrationConnectionId) {
        this.integrationConnectionId = integrationConnectionId;
    }

    /** Ce que la vérification a appris ; la base et l'identifiant sont ceux saisis. */
    public void applyProbe(
            String baseUrl,
            String database,
            String login,
            LocalDate keyExpiresOn,
            AccountingProbe probe) {
        this.baseUrl = baseUrl;
        this.databaseName = database;
        this.login = login;
        if (!java.util.Objects.equals(this.keyExpiresOn, keyExpiresOn)) {
            this.keyWarnedDays = null;
        }
        this.keyExpiresOn = keyExpiresOn;
        this.transport = probe.transport();
        this.remoteUserId = probe.remoteUserId();
        this.serverVersion = probe.serverVersion();
        this.companyId = probe.companyId();
        this.companyName = probe.companyName();
        this.companyVat = probe.companyVat();
        this.companyRegistry = probe.companyRegistry();
        this.lockDate = probe.lockDate();
        this.taxLockDate = probe.taxLockDate();
    }

    public void storeSetup(String setupJson, LocalDate lockDate, LocalDate taxLockDate,
            LocalDateTime at) {
        this.setupJson = setupJson;
        this.lockDate = lockDate;
        this.taxLockDate = taxLockDate;
        this.setupReadAt = at;
    }

    /** Point d'appel du logiciel, avec la clé déchiffrée du socle. */
    public AccountingEndpoint endpoint(String apiKey) {
        return new AccountingEndpoint(
                baseUrl, databaseName, login, apiKey, transport, remoteUserId, serverVersion);
    }

    /** Même logiciel : même adresse et même base. */
    public boolean sameSoftware(String url, String database) {
        return baseUrl.equalsIgnoreCase(url)
                && java.util.Objects.equals(blankToNull(databaseName), blankToNull(database));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    public Long getId() {
        return id;
    }

    public Long getIntegrationConnectionId() {
        return integrationConnectionId;
    }

    public IntegrationProvider getProvider() {
        return provider;
    }

    public Transport getTransport() {
        return transport;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getDatabaseName() {
        return databaseName;
    }

    public String getLogin() {
        return login;
    }

    public String getServerVersion() {
        return serverVersion;
    }

    public Long getCompanyId() {
        return companyId;
    }

    public String getCompanyName() {
        return companyName;
    }

    public String getCompanyVat() {
        return companyVat;
    }

    public String getCompanyRegistry() {
        return companyRegistry;
    }

    public LocalDate getKeyExpiresOn() {
        return keyExpiresOn;
    }

    public LocalDate getLockDate() {
        return lockDate;
    }

    public LocalDate getTaxLockDate() {
        return taxLockDate;
    }

    public String getSetupJson() {
        return setupJson;
    }

    public LocalDateTime getSetupReadAt() {
        return setupReadAt;
    }
}
