package com.example.backend.deals;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.BaseEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.people.CampaignContactEntity;
import com.example.backend.people.CampaignEntity;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.CustomerContactEntity;
import com.example.backend.people.CustomerEntity;
import com.example.backend.people.LeadEntity;
import com.example.backend.people.SocieteEntity;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.time.LocalDateTime;
import org.hibernate.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * ADR 0015, lot 1 : personnes, clients, affaires et comptes. La base elle-même refuse un lien entre
 * deux agences, un deuxième dossier pour une affaire et un compte clos sans date ni motif.
 */
@BackendE2ETest
class PeopleAndDealsSchemaBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-DEALS-A";
    private static final String B = "ORG-DEALS-B";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager em;

    private Long contactA;
    private Long opportunityA;
    private Long customerA;

    @BeforeEach
    void seed() {
        contactA = save(A, contact()).getId();
        opportunityA = save(A, opportunity()).getId();
        customerA = save(A, customer()).getId();
    }

    @Test
    void wholeChain_isStoredAndReadBack() {
        SocieteEntity societe = new SocieteEntity();
        societe.setName("SCI Atlas");
        save(A, societe);
        em.find(ContactEntity.class, contactA).setSocieteId(societe.getId());

        CampaignEntity campaign = new CampaignEntity();
        campaign.setName("Rentrée");
        save(A, campaign);
        CampaignContactEntity member = new CampaignContactEntity();
        member.setCampaignId(campaign.getId());
        member.setContactId(contactA);
        save(A, member);

        LeadEntity lead = new LeadEntity();
        lead.setCampaignId(campaign.getId());
        lead.setContactId(contactA);
        save(A, lead);

        ContactOpportunityEntity role = new ContactOpportunityEntity();
        role.setContactId(contactA);
        role.setOpportunityId(opportunityA);
        role.setRole("BUYER");
        save(A, role);

        CustomerContactEntity holder = new CustomerContactEntity();
        holder.setCustomerId(customerA);
        holder.setContactId(contactA);
        holder.setRole(CustomerContactEntity.Role.HOLDER);
        save(A, holder);

        // Une affaire ouvre plusieurs comptes.
        Long sale = save(A, account(AccountEntity.Kind.SALE)).getId();
        save(A, account(AccountEntity.Kind.MANAGEMENT));

        Dossier dossier = dossier(A);
        dossier.setLeadId(lead.getId());
        lead.setName(dossier.getLeadName());
        lead.setPhone(dossier.getLeadPhone());
        lead.setEmail(dossier.getLeadEmail());
        dossier.setOpportunityId(opportunityA);
        em.flush();
        em.clear();

        Dossier read = em.find(Dossier.class, dossier.getId());
        assertThat(read.getLeadId()).isEqualTo(lead.getId());
        assertThat(read.getOpportunityId()).isEqualTo(opportunityA);
        AccountEntity account = em.find(AccountEntity.class, sale);
        assertThat(account.getStatus()).isEqualTo(AccountEntity.Status.OPEN);
        assertThat(account.getCustomerId()).isEqualTo(customerA);
    }

    @Test
    void linkToAnotherAgency_isRefusedByTheDatabase() {
        Long dossierB = dossier(B).getId();
        Long customerB = save(B, customer()).getId();
        Long opportunityB = save(B, opportunity()).getId();
        Long leadA = save(A, new LeadEntity()).getId();
        em.flush();

        assertRefused("UPDATE dossier SET opportunity_id = " + opportunityA + where(dossierB));
        assertRefused("UPDATE dossier SET lead_id = " + leadA + where(dossierB));
        assertRefused(insert("lead", "contact_id", B, String.valueOf(contactA)));
        assertRefused(
                insert(
                        "contact_opportunity",
                        "contact_id, opportunity_id, role",
                        B,
                        contactA + ", " + opportunityB + ", 'BUYER'"));
        assertRefused(
                insert(
                        "customer_contact",
                        "customer_id, contact_id, role",
                        B,
                        customerB + ", " + contactA + ", 'HOLDER'"));
        assertRefused(
                insert(
                        "account",
                        "customer_id, opportunity_id, kind, status, opened_at",
                        B,
                        customerA + ", " + opportunityB + ", 'SALE', 'OPEN', CURRENT_TIMESTAMP"));
    }

    @Test
    void oneDossierPerOpportunity() {
        dossier(A).setOpportunityId(opportunityA);
        Long second = dossier(A).getId();
        em.flush();
        assertRefused("UPDATE dossier SET opportunity_id = " + opportunityA + where(second));
    }

    @Test
    void closedAccount_needsDateAndReason() {
        Long id = save(A, account(AccountEntity.Kind.SALE)).getId();
        em.flush();
        assertRefused("UPDATE account SET status = 'CLOSED'" + where(id));
        assertRefused("UPDATE account SET close_reason = 'x'" + where(id));
        assertRefused("UPDATE account SET status = 'PAID'" + where(id));
        assertThat(
                        jdbc.update(
                                "UPDATE account SET status = 'CLOSED', closed_at ="
                                        + " CURRENT_TIMESTAMP, close_reason = 'Honoraires réglés'"
                                        + where(id)))
                .isOne();
    }

    @Test
    void agencyFilter_hidesPeopleAndAccountsOfAnotherAgency() {
        Long account = save(A, account(AccountEntity.Kind.SALE)).getId();
        em.flush();
        em.clear();
        em.unwrap(Session.class).enableFilter("orgIdFilter").setParameter("orgId", B);

        assertThat(em.find(ContactEntity.class, contactA)).isNull();
        assertThat(em.find(CustomerEntity.class, customerA)).isNull();
        assertThat(em.find(OpportunityEntity.class, opportunityA)).isNull();
        assertThat(em.find(AccountEntity.class, account)).isNull();
    }

    private static String where(Long id) {
        return " WHERE id = " + id;
    }

    private static String insert(String table, String columns, String org, String values) {
        return "INSERT INTO "
                + table
                + " (org_id, created_at, updated_at, "
                + columns
                + ") VALUES ('"
                + org
                + "', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, "
                + values
                + ")";
    }

    /** Contrainte violée (SQLState 23xxx) ; le point de reprise garde la transaction utilisable. */
    private void assertRefused(String sql) {
        String state =
                jdbc.execute(
                        (ConnectionCallback<String>)
                                c -> {
                                    Savepoint before = c.setSavepoint();
                                    try (Statement s = c.createStatement()) {
                                        s.executeUpdate(sql);
                                        return "acceptée";
                                    } catch (SQLException e) {
                                        return e.getSQLState();
                                    } finally {
                                        c.rollback(before);
                                    }
                                });
        assertThat(state).as(sql).startsWith("23");
    }

    private Dossier dossier(String org) {
        return data.dossierBuilder().withOrgId(org).withLeadName("Client").persist();
    }

    private <T extends BaseEntity> T save(String org, T entity) {
        entity.setOrgId(org);
        em.persist(entity);
        return entity;
    }

    private static ContactEntity contact() {
        ContactEntity c = new ContactEntity();
        c.setDisplayName("Samira Alami");
        return c;
    }

    private static CustomerEntity customer() {
        CustomerEntity c = new CustomerEntity();
        c.setDisplayName("Samira Alami");
        return c;
    }

    private static OpportunityEntity opportunity() {
        OpportunityEntity o = new OpportunityEntity();
        o.setKind(OpportunityEntity.Kind.PURCHASE);
        return o;
    }

    private AccountEntity account(AccountEntity.Kind kind) {
        AccountEntity a = new AccountEntity();
        a.setCustomerId(customerA);
        a.setOpportunityId(opportunityA);
        a.setKind(kind);
        a.setStatus(AccountEntity.Status.OPEN);
        a.setOpenedAt(LocalDateTime.now());
        return a;
    }
}
