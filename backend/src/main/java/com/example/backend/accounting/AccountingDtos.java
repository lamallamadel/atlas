package com.example.backend.accounting;

import com.example.backend.accounting.connector.AccountingEndpoint.Transport;
import com.example.backend.accounting.connector.AccountingSetup;
import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationProvider;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Échanges de l'API de connexion au logiciel comptable et des correspondances (SF-25 § 8). */
public final class AccountingDtos {

    private AccountingDtos() {}

    /**
     * Relier le logiciel. {@code login} n'est exigé que par Odoo 17 et 18 ; {@code keyExpiresOn}
     * est la date d'expiration choisie en créant la clé dans Odoo (trois mois au plus).
     */
    public record ConnectRequest(
            IntegrationProvider provider,
            String baseUrl,
            String database,
            String login,
            String apiKey,
            LocalDate keyExpiresOn) {}

    /** État de la connexion, sans clé. {@code status} : {@code DECONNECTEE} si rien n'est relié. */
    public record ConnectionView(
            ConnectionStatus status,
            IntegrationProvider provider,
            String baseUrl,
            String database,
            String login,
            Transport transport,
            String serverVersion,
            String companyName,
            String companyVat,
            LocalDate keyExpiresOn,
            LocalDate lockDate,
            LocalDate taxLockDate,
            LocalDateTime setupReadAt,
            boolean ready,
            List<String> warnings) {}

    public record TaxMappingInput(
            Integer tvaRate, LocalDate validFrom, Long remoteId, String cgncAccount) {}

    public record JournalMappingInput(JournalUsage usage, Long remoteId, String cgncAccount) {}

    public record FeeMappingInput(FeeKind feeKind, Long remoteId, String cgncAccount) {}

    /** Correspondances de l'agence : remplacent toutes les précédentes. */
    public record MappingsInput(
            List<TaxMappingInput> taxes,
            List<JournalMappingInput> journals,
            List<FeeMappingInput> fees) {}

    /** Une ligne de correspondance, faite ou à faire, avec ce qu'Atlas propose. */
    public record MappingRow(
            String key,
            String label,
            LocalDate validFrom,
            Long remoteId,
            String remoteLabel,
            String cgncAccount,
            Long proposedRemoteId,
            String cgncHint) {}

    /**
     * Ce que le logiciel offre et ce que l'agence a associé. {@code missing} : ce qui manque pour
     * valider une demande ordinaire (journal des ventes, TVA à 20 %, un article d'honoraires).
     */
    public record MappingsView(
            AccountingSetup setup,
            List<MappingRow> taxes,
            List<MappingRow> journals,
            List<MappingRow> fees,
            List<String> missing) {}
}
