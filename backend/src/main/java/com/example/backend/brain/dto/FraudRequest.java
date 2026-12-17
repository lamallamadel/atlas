package com.example.backend.brain.dto;

import com.example.backend.brain.ListingFacts;
import com.example.backend.entity.Annonce;
import com.fasterxml.jackson.annotation.JsonProperty;

public class FraudRequest {

    private String titre;
    private Double prix;
    private Double surface;
    private String ville;

    @JsonProperty("type_bien")
    private String typeBien;

    @JsonProperty("vendeur_nouveau")
    private Boolean vendeurNouveau = false;

    /** Opération (SALE, RENT…) : un loyer ne se compare pas à un prix de vente au m². */
    private String transaction;

    public static FraudRequest from(Annonce annonce) {
        return of(ListingFacts.of(annonce));
    }

    public static FraudRequest of(ListingFacts facts) {
        FraudRequest req = new FraudRequest();
        req.titre = facts.title() != null ? facts.title() : "";
        req.prix = facts.price() != null ? facts.price().doubleValue() : null;
        req.surface = facts.surface();
        req.ville = facts.city();
        String category = ListingFacts.categoryLabel(facts.category());
        req.typeBien = category != null ? category.toUpperCase(java.util.Locale.ROOT) : null;
        req.transaction = facts.type() != null ? facts.type().name() : null;
        req.vendeurNouveau = false;
        return req;
    }

    public String getTransaction() {
        return transaction;
    }

    public void setTransaction(String transaction) {
        this.transaction = transaction;
    }

    public String getTitre() {
        return titre;
    }

    public void setTitre(String titre) {
        this.titre = titre;
    }

    public Double getPrix() {
        return prix;
    }

    public void setPrix(Double prix) {
        this.prix = prix;
    }

    public Double getSurface() {
        return surface;
    }

    public void setSurface(Double surface) {
        this.surface = surface;
    }

    public String getVille() {
        return ville;
    }

    public void setVille(String ville) {
        this.ville = ville;
    }

    public String getTypeBien() {
        return typeBien;
    }

    public void setTypeBien(String typeBien) {
        this.typeBien = typeBien;
    }

    public Boolean getVendeurNouveau() {
        return vendeurNouveau;
    }

    public void setVendeurNouveau(Boolean vendeurNouveau) {
        this.vendeurNouveau = vendeurNouveau;
    }
}
