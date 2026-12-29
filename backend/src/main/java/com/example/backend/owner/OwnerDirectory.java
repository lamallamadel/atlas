package com.example.backend.owner;

/** Annuaire des comptes propriétaires (Keycloak en production). */
public interface OwnerDirectory {

    /**
     * Crée le compte de rôle {@code OWNER} rattaché à son organisation personnelle ; renvoie
     * l'identifiant du compte. Lève 409 si l'identifiant de connexion existe déjà.
     */
    String createOwner(OwnerAccount account);

    /**
     * Remplace le mot de passe du compte et ferme toutes ses sessions (un appareil volé ou prêté
     * perd l'accès). Lève 400 {@code PASSWORD_REJECTED} si la politique de l'annuaire le refuse
     * (par exemple un des derniers mots de passe).
     */
    void resetPassword(String userId, String password);

    /**
     * Supprime le compte et ses sessions (R-PROP-14) ; un compte déjà absent n'est pas une erreur.
     * Lève 502 ou 503 si l'annuaire ne le supprime pas.
     */
    void deleteOwner(String userId);

    record OwnerAccount(
            String username,
            String phone,
            String email,
            String firstName,
            String lastName,
            String password,
            String orgId) {}
}
