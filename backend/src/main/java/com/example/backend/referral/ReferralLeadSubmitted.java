package com.example.backend.referral;

/**
 * Demande de démo de la vitrine envoyée avec un code de parrainage (SF-14, R-PAR-02). Publiée
 * dans la transaction de la demande ; l'attribution est enregistrée après sa validation.
 *
 * @param fromLink le code vient d'un lien {@code /biz?ref=} retenu par le navigateur, pas d'une
 *     saisie
 * @param clickedAtEpochMillis premier clic sur le lien, selon le navigateur (borné côté serveur)
 */
public record ReferralLeadSubmitted(
        Long dossierId,
        String code,
        boolean fromLink,
        Long clickedAtEpochMillis,
        String name,
        String email,
        String phone) {}
