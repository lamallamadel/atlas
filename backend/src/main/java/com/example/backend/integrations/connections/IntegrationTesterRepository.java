package com.example.backend.integrations.connections;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntegrationTesterRepository extends JpaRepository<IntegrationTester, Long> {

    boolean existsByProviderAndProductAndEmail(
            IntegrationProvider provider, IntegrationProduct product, String email);

    List<IntegrationTester> findByProviderAndProductOrderByEmailAsc(
            IntegrationProvider provider, IntegrationProduct product);

    boolean existsByProviderAndEmail(IntegrationProvider provider, String email);

    /**
     * Testeurs distincts d'un éditeur, toutes applications : Google compte sa limite par client
     * OAuth, que partagent Agenda, Gmail, Contacts et Drive (R-INT-10).
     */
    @org.springframework.data.jpa.repository.Query(
            "select count(distinct t.email) from IntegrationTester t where t.provider = :provider")
    long countDistinctEmails(
            @org.springframework.data.repository.query.Param("provider")
                    IntegrationProvider provider);
}
