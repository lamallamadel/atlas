package com.example.backend.people;

import java.time.LocalDate;

/** Où en est une campagne, d'après ses dates. Sans dates, elle court. */
public enum CampaignState {
    ACTIVE,
    UPCOMING,
    ENDED;

    public static CampaignState of(CampaignEntity c, LocalDate today) {
        if (c.getEndsOn() != null && c.getEndsOn().isBefore(today)) {
            return ENDED;
        }
        return c.getStartsOn() != null && c.getStartsOn().isAfter(today) ? UPCOMING : ACTIVE;
    }
}
