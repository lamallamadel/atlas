package com.example.backend.branding;

/**
 * Agence vue du portail : carte « Proposé par » de la fiche annonce et en-tête de sa page. Rien
 * d'interne (ni identifiant d'organisation, ni réglages) : seulement ce que l'agence a choisi de
 * publier dans Paramètres → Informations.
 */
public record PublicAgency(
        String key,
        String path,
        String name,
        boolean verified,
        String logoUrl,
        String location,
        String city,
        String phone,
        String email,
        String website,
        String brandColor,
        String accentColor) {

    public static PublicAgency from(AgencyBrand b) {
        return b == null
                ? null
                : new PublicAgency(
                        b.key(),
                        b.path(),
                        b.name(),
                        b.verified(),
                        b.logoPath(),
                        b.location(),
                        b.city(),
                        b.phone(),
                        b.email(),
                        b.website(),
                        b.brandColor(),
                        b.accentColor());
    }
}
