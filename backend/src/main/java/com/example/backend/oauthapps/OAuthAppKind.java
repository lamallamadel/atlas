package com.example.backend.oauthapps;

/** Genre d'une application d'agence. */
public enum OAuthAppKind {
    /** Application privée (SF-28) : client confidentiel, ouvre l'API publique. */
    SERVER,
    /** Assistant connecté (SF-29) : client public, n'ouvre que le serveur MCP. */
    MCP
}
