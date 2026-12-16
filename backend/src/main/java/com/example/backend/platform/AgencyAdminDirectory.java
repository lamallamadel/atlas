package com.example.backend.platform;

/** Annuaire où naît le compte du premier administrateur d'une agence (Keycloak en production). */
public interface AgencyAdminDirectory {

    record AdminAccount(String email, String firstName, String lastName, String orgId) {}

    /**
     * Crée le compte de rôle {@code ADMIN} rattaché à l'agence, sans mot de passe ; renvoie son
     * identifiant. Lève 409 {@code ACCOUNT_EXISTS} si l'adresse a déjà un compte, 503 si l'annuaire
     * ne répond pas ; dans les deux cas, aucun compte ne reste.
     */
    String create(AdminAccount account);

    /**
     * Envoie l'e-mail qui fait choisir le mot de passe. {@code false} si l'e-mail n'est pas parti ;
     * 404 si le compte n'est pas de cette agence.
     */
    boolean sendInvitation(String orgId, String userId);

    /** Supprime un compte qui vient d'être créé ; ne lève rien. */
    void remove(String userId);
}
