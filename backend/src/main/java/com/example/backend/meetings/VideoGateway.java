package com.example.backend.meetings;

/** Serveur de visio (ADR 0016) : réglé et utilisable, ou non. */
public interface VideoGateway {

    boolean ready();
}
