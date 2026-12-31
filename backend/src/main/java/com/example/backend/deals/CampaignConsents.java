package com.example.backend.deals;

import com.example.backend.entity.Dossier;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.DossierWhatsAppTemplateService;
import org.springframework.stereotype.Component;

/**
 * Dossier par lequel un contact reçoit la relance d'une campagne, et son accord. L'accord est celui
 * de ce dossier, comme à l'envoi : un contact sans dossier n'a pas d'accord confirmé.
 */
@Component
public class CampaignConsents {

    private final DossierRepository dossiers;
    private final DealConversionService conversion;
    private final DossierWhatsAppTemplateService templates;

    public CampaignConsents(
            DossierRepository dossiers,
            DealConversionService conversion,
            DossierWhatsAppTemplateService templates) {
        this.dossiers = dossiers;
        this.conversion = conversion;
        this.templates = templates;
    }

    /** Dossier le plus récent où la personne est le client, pas le notaire ou la banque. */
    Dossier dossierOf(String org, Long contactId) {
        return dossiers.findByContact(org, contactId).stream()
                .filter(d -> contactId.equals(conversion.personOf(d)))
                .findFirst()
                .orElse(null);
    }

    /** Le contact a confirmé son accord pour recevoir des propositions par WhatsApp. */
    boolean confirmed(String org, Long contactId) {
        Dossier dossier = dossierOf(org, contactId);
        return dossier != null && templates.marketingConfirmed(dossier.getId());
    }
}
