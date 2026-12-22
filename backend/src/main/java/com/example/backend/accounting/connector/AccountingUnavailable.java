package com.example.backend.accounting.connector;

import java.time.Duration;

/** Logiciel comptable momentanément injoignable (réseau, 5xx, 429) : l'opération attendra. */
public class AccountingUnavailable extends RuntimeException {

    private final Duration retryAfter;

    public AccountingUnavailable(String message, Duration retryAfter) {
        super(message);
        this.retryAfter = retryAfter;
    }

    /** Délai demandé par le logiciel ({@code Retry-After}), ou {@code null}. */
    public Duration retryAfter() {
        return retryAfter;
    }
}
