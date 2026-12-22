package com.example.backend.publicapi;

import com.example.backend.entity.Dossier;
import jakarta.persistence.PostPersist;

/**
 * {@code dossier.created} pour tout dossier enregistré, quel que soit le chemin (écran, API,
 * import, WhatsApp, e-mail, portail) : l'événement ne part qu'après le commit (SF-20, CA-API-004).
 */
public class DossierApiEventListener {

    @PostPersist
    public void created(Dossier dossier) {
        ApiEvents.emit(dossier.getOrgId(), ApiEvent.DOSSIER_CREATED, ApiEvents.dossier(dossier));
    }
}
