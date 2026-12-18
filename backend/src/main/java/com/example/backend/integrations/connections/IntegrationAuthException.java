package com.example.backend.integrations.connections;

/** L'éditeur refuse l'accès pour de bon (autorisation retirée, renouvellement refusé). */
public class IntegrationAuthException extends RuntimeException {

    public IntegrationAuthException(String message) {
        super(message);
    }
}
