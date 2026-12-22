package com.example.backend.accounting;

import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.IntegrationProduct;
import org.springframework.stereotype.Component;

/**
 * Le logiciel comptable de l'agence est-il relié (connexion d'agence SF-15, produit {@code
 * ACCOUNTING}) ? Sans lui, aucune demande ne se valide : rien ne pourrait l'émettre.
 */
@Component
public class AccountingConnectionCheck {

    private final IntegrationConnectionRepository connections;

    public AccountingConnectionCheck(IntegrationConnectionRepository connections) {
        this.connections = connections;
    }

    public boolean connected(String orgId) {
        return connections.findByOrgIdOrderByIdAsc(orgId).stream()
                .anyMatch(
                        c ->
                                c.getProduct() == IntegrationProduct.ACCOUNTING
                                        && c.getStatus() == ConnectionStatus.CONNECTEE);
    }
}
