package com.example.backend.branding;

import org.springframework.stereotype.Component;

/** En-tête de l'agence pour ses documents imprimables ; chaîne vide si elle est introuvable. */
@Component
public class AgencyDocuments {

    private final AgencyBrandService brands;

    public AgencyDocuments(AgencyBrandService brands) {
        this.brands = brands;
    }

    public String letterhead(String orgId) {
        return brands.brand(orgId)
                .map(b -> AgencyLetterhead.html(b, brands.logoDataUri(b)))
                .orElse("");
    }
}
