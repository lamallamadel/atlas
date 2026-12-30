package com.example.backend.support;

import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.repository.WhatsAppTemplateRepository;
import java.util.List;
import org.springframework.stereotype.Component;

/** Modèles de la bibliothèque d'Atlas déjà approuvés par Meta pour une agence de test. */
@Component
public class WhatsAppTemplates {

    private final WhatsAppTemplateRepository templates;

    public WhatsAppTemplates(WhatsAppTemplateRepository templates) {
        this.templates = templates;
    }

    /** Toutes les langues du modèle ; rendues dans l'ordre de la bibliothèque (français d'abord). */
    public List<WhatsAppTemplate> approve(String orgId, String name) {
        return WhatsAppTemplateCatalog.versions(name).stream()
                .map(
                        e -> {
                            WhatsAppTemplate t = e.draft("https://atlas.test");
                            t.setOrgId(orgId);
                            t.setStatus(TemplateStatus.APPROVED);
                            t.setWhatsAppTemplateId(
                                    "meta-" + orgId + "-" + name + "-" + e.language());
                            return templates.save(t);
                        })
                .toList();
    }
}
