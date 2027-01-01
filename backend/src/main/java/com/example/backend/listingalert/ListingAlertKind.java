package com.example.backend.listingalert;

/**
 * Nature d'une alerte de diffusion ({@code LISTING_ALERT_KIND}, SF-33 § 6). La gravité est fixée
 * par la nature : une annonce encore en ligne pour un bien conclu trompe le visiteur, un prix
 * inhabituel demande seulement un regard.
 */
public enum ListingAlertKind {
    MISSING_FIELD(ListingAlertSeverity.MEDIUM),
    PHOTOS(ListingAlertSeverity.MEDIUM),
    DUPLICATE(ListingAlertSeverity.MEDIUM),
    PRICE_OUTLIER(ListingAlertSeverity.MEDIUM),
    FEED_STALE(ListingAlertSeverity.HIGH),
    SOLD_STILL_PUBLISHED(ListingAlertSeverity.HIGH),
    NO_REQUEST_30D(ListingAlertSeverity.LOW);

    private final ListingAlertSeverity severity;

    ListingAlertKind(ListingAlertSeverity severity) {
        this.severity = severity;
    }

    public ListingAlertSeverity severity() {
        return severity;
    }
}
