package com.example.backend.listingalert;

/**
 * Une annonce vient d'être publiée, modifiée ou ses photos ont changé : ses contrôles de diffusion
 * sont à refaire une fois l'écriture validée (SF-33, EX-AGT-100).
 */
public record ListingCheckRequested(String orgId, Long annonceId) {}
