package com.example.backend.whatsapptemplates;

import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.repository.WhatsAppTemplateRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Message WhatsApp envoyé par Atlas tout seul (accusé de réception, rappel, confirmation) : prêt
 * seulement si l'agence a relié son numéro et si Meta a approuvé ce modèle dans cette langue. Sinon
 * l'appelant passe au canal suivant : avant, le message partait et Meta le refusait.
 */
@Component
public class AutomaticTemplates {

    private final WhatsAppProviderConfigRepository configs;
    private final WhatsAppTemplateRepository templates;

    public AutomaticTemplates(
            WhatsAppProviderConfigRepository configs, WhatsAppTemplateRepository templates) {
        this.configs = configs;
        this.templates = templates;
    }

    /**
     * Contenu du message, ou vide si WhatsApp n'est pas possible.
     *
     * @param values valeurs des parties variables, dans l'ordre du modèle
     */
    public Optional<Map<String, Object>> payload(
            String orgId, String name, String language, List<String> values) {
        return text(orgId, name, language)
                .filter(text -> text.fields().size() == values.size())
                .map(text -> payload(language, text, values));
    }

    public boolean ready(String orgId, String name, String language) {
        return text(orgId, name, language).isPresent();
    }

    private Optional<TemplateText> text(String orgId, String name, String language) {
        if (!configs.findByOrgId(orgId)
                .map(WhatsAppProviderConfig::getEnabled)
                .orElse(false)) {
            return Optional.empty();
        }
        return templates
                .findByOrgIdAndNameAndLanguage(orgId, name, language)
                .filter(t -> t.getStatus() == TemplateStatus.APPROVED)
                .map(TemplateText::of)
                .filter(TemplateText::fillable);
    }

    public static Map<String, Object> payload(
            String language, TemplateText text, List<String> values) {
        List<String> clean = values.stream().map(AutomaticTemplates::parameter).toList();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("language", language);
        if (!clean.isEmpty()) {
            payload.put(
                    "components",
                    List.of(
                            Map.of(
                                    "type",
                                    "body",
                                    "parameters",
                                    clean.stream()
                                            .map(v -> Map.of("type", "text", "text", v))
                                            .toList())));
        }
        payload.put("body", text.fill(clean));
        return payload;
    }

    /** Meta refuse un paramètre vide, avec un saut de ligne ou plusieurs espaces. */
    public static String parameter(String value) {
        String clean = value == null ? "" : value.replaceAll("[\\s\\h]+", " ").strip();
        return clean.isEmpty() ? "—" : clean;
    }
}
