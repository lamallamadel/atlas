package com.example.backend.integrations.connections;

import java.util.List;

/**
 * Une application qu'un membre ou l'agence relie à Atlas (SF-15) : connexion OAuth et jetons. Ce
 * que l'application synchronise ensuite (événements, e-mails, factures…) est propre à chaque
 * produit ; le socle ne s'occupe que de la connexion, des jetons et de l'état.
 *
 * <p>Erreurs : {@link IntegrationAuthException} quand l'éditeur refuse définitivement (jeton
 * révoqué, {@code invalid_grant}), {@link IntegrationTransientException} pour une panne passagère
 * ou une limite de débit.
 */
public interface IntegrationConnector {

    /** Jetons rendus par l'éditeur ; {@code grantedScopes} vide quand l'éditeur ne le dit pas. */
    record Tokens(
            String accessToken, String refreshToken, long expiresInSeconds, String grantedScopes) {}

    /** Compte relié : identifiant stable chez l'éditeur et ce qu'on en montre au membre. */
    record Account(String id, String label) {}

    IntegrationProvider provider();

    IntegrationProduct product();

    /** Identifiants de la plateforme présents chez Atlas : la connexion peut être proposée. */
    boolean configured();

    /** Autorisations demandées, limitées à ce que la spec de l'application décrit (R-INT-04). */
    List<String> requiredScopes();

    String authorizationUrl(String state, String redirectUri);

    Tokens exchange(String code, String redirectUri);

    Tokens refresh(String refreshToken);

    Account account(String accessToken);

    /** Retire l'autorisation chez l'éditeur (EX-INT-009) ; sans effet si l'éditeur l'ignore. */
    default void revoke(String token) {}
}
