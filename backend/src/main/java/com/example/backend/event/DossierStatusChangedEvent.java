package com.example.backend.event;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import org.springframework.context.ApplicationEvent;

public class DossierStatusChangedEvent extends ApplicationEvent {

    private final Dossier dossier;
    private final DossierStatus fromStatus;
    private final DossierStatus toStatus;
    private final String userId;
    private final String reason;
    private final String fromCode;
    private final String toCode;

    public DossierStatusChangedEvent(
            Object source,
            Dossier dossier,
            DossierStatus fromStatus,
            DossierStatus toStatus,
            String userId,
            String reason) {
        this(source, dossier, fromStatus, toStatus, null, null, userId, reason);
    }

    /** Avec les codes de statut (ADR 0004), qui font foi. */
    public DossierStatusChangedEvent(
            Object source,
            Dossier dossier,
            DossierStatus fromStatus,
            DossierStatus toStatus,
            String fromCode,
            String toCode,
            String userId,
            String reason) {
        super(source);
        this.fromCode = fromCode;
        this.toCode = toCode;
        this.dossier = dossier;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.userId = userId;
        this.reason = reason;
    }

    public String getFromCode() {
        return fromCode;
    }

    public String getToCode() {
        return toCode;
    }

    public Dossier getDossier() {
        return dossier;
    }

    public DossierStatus getFromStatus() {
        return fromStatus;
    }

    public DossierStatus getToStatus() {
        return toStatus;
    }

    public String getUserId() {
        return userId;
    }

    public String getReason() {
        return reason;
    }
}
