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

    record OwnerAccount(
            String username,
            String phone,
            String email,
            String firstName,
            String lastName,
            String password,
            String orgId) {}
}
