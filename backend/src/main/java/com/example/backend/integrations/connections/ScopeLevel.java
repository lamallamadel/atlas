package com.example.backend.integrations.connections;

/**
 * Portée d'une connexion : celle d'un membre, qui reste la sienne (R-INT-01), ou celle de l'agence,
 * reliée par un administrateur (R-INT-02).
 */
public enum ScopeLevel {
    USER,
    ORG
}
