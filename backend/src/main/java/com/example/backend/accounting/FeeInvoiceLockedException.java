package com.example.backend.accounting;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Modification refusée d'un document émis ou d'une demande qui n'est plus en préparation. */
public class FeeInvoiceLockedException extends ResponseStatusException {

    public FeeInvoiceLockedException(String reason) {
        super(HttpStatus.CONFLICT, reason);
    }
}
