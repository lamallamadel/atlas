package com.example.backend.accounting.connector;

import java.time.LocalDate;

/**
 * Ce que la vérification d'une connexion a appris du logiciel : version, transport retenu, société
 * comptable et dates de clôture.
 */
public record AccountingProbe(
        String serverVersion,
        AccountingEndpoint.Transport transport,
        Long remoteUserId,
        Long companyId,
        String companyName,
        String companyVat,
        String companyRegistry,
        LocalDate lockDate,
        LocalDate taxLockDate) {}
