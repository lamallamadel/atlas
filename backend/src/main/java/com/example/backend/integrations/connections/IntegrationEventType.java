package com.example.backend.integrations.connections;

/** Ce que le journal des intégrations retient (EX-INT-014). */
public enum IntegrationEventType {
    CONNECTED,
    INCOMPLETE,
    RECONNECT_REQUIRED,
    SYNC_DELAYED,
    RECOVERED,
    DISCONNECTED,
    REVOKE_FAILED,
    PURGED,
    EXPIRED,
    MEMBER_LEFT,
    APP_FORBIDDEN,
    SUSPENDED,
    RESUMED
}
