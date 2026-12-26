package com.example.backend.deals;

import com.example.backend.dto.WhatsAppTemplateOption;
import com.example.backend.dto.WhatsAppTemplateSendRequest;
import com.example.backend.entity.Dossier;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.people.PhoneNumbers;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.DossierWhatsAppTemplateService;
import com.example.backend.util.TenantContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Relance WhatsApp des contacts d'une campagne. Chaque message part du dossier de la personne par
 * {@link DossierWhatsAppTemplateService} : mêmes contrôles (accord marketing confirmé, modèle
 * approuvé, une relance par jour), même trace dans le dossier. Sans transaction d'ensemble : un
 * envoi qui échoue n'annule pas les autres.
 */
@Service
public class CampaignMessageService {

    static final int MAX_CONTACTS = 500;

    public record Reason(String text, int count) {}

    /**
     * @param example texte du premier message prêt
     */
    public record Audience(int total, int ready, String example, List<Reason> excluded) {}

    public record SendResult(int sent, int failed) {}

    private record Evaluation(Audience audience, List<Long> dossierIds) {}

    private final CampaignService campaigns;
    private final ContactRepository contacts;
    private final DossierRepository dossiers;
    private final DealConversionService conversion;
    private final DossierWhatsAppTemplateService templates;

    public CampaignMessageService(
            CampaignService campaigns,
            ContactRepository contacts,
            DossierRepository dossiers,
            DealConversionService conversion,
            DossierWhatsAppTemplateService templates) {
        this.campaigns = campaigns;
        this.contacts = contacts;
        this.dossiers = dossiers;
        this.conversion = conversion;
        this.templates = templates;
    }

    public Audience audience(Long campaignId, String language) {
        return evaluate(campaignId, language).audience();
    }

    /**
     * @param expected nombre de destinataires annoncé à l'écran : s'il a changé, rien ne part
     */
    public SendResult send(Long campaignId, String language, int expected) {
        Evaluation e = evaluate(campaignId, language);
        if (e.dossierIds().isEmpty() || e.dossierIds().size() != expected) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Le nombre de destinataires a changé : vérifiez-le avant d'envoyer.");
        }
        int sent = 0;
        for (Long dossierId : e.dossierIds()) {
            try {
                templates.send(
                        dossierId,
                        new WhatsAppTemplateSendRequest(
                                WhatsAppTemplateCatalog.FOLLOW_UP, language, null));
                sent++;
            } catch (RuntimeException ex) {
                org.slf4j.LoggerFactory.getLogger(CampaignMessageService.class)
                        .warn("Relance de campagne refusée pour le dossier {}", dossierId, ex);
            }
        }
        return new SendResult(sent, e.dossierIds().size() - sent);
    }

    private Evaluation evaluate(Long campaignId, String language) {
        CampaignService.requireManager();
        campaigns.require(campaignId);
        if (!"fr".equals(language) && !"ar".equals(language)) {
            throw new IllegalArgumentException("Langue attendue : fr ou ar.");
        }
        String org = TenantContext.getOrgId();
        Page<ContactEntity> found =
                contacts.findOfCampaign(
                        org, campaignId, PageRequest.of(0, MAX_CONTACTS, Sort.by("id")));
        if (found.getTotalElements() > MAX_CONTACTS) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Une relance va à "
                            + MAX_CONTACTS
                            + " contacts au plus : répartissez-les dans plusieurs campagnes.");
        }
        List<Long> ready = new ArrayList<>();
        Map<String, Integer> excluded = new LinkedHashMap<>();
        Set<String> phones = new HashSet<>();
        String example = null;
        for (ContactEntity contact : found) {
            Dossier dossier = dossierOf(org, contact.getId());
            String reason;
            if (dossier == null) {
                reason = "Aucun dossier dont il est le client principal.";
            } else if (dossier.getLeadPhone() != null && !phones.add(phone(dossier))) {
                // Un couple partage souvent un téléphone : un seul message par numéro.
                reason = "Même numéro qu'un autre contact de la campagne.";
            } else {
                WhatsAppTemplateOption option =
                        templates.options(dossier.getId(), null).stream()
                                .filter(o -> WhatsAppTemplateCatalog.FOLLOW_UP.equals(o.name()))
                                .filter(o -> language.equals(o.language()))
                                .findFirst()
                                .orElseThrow();
                reason = option.blockers().isEmpty() ? null : option.blockers().get(0);
                if (reason == null) {
                    ready.add(dossier.getId());
                    example = example == null ? option.text() : example;
                }
            }
            if (reason != null) {
                excluded.merge(reason, 1, Integer::sum);
            }
        }
        List<Reason> reasons =
                excluded.entrySet().stream()
                        .map(x -> new Reason(x.getKey(), x.getValue()))
                        .sorted(Comparator.comparingInt(Reason::count).reversed())
                        .toList();
        return new Evaluation(
                new Audience((int) found.getTotalElements(), ready.size(), example, reasons),
                ready);
    }

    /** Dossier le plus récent où la personne est le client, pas le notaire ou la banque. */
    private Dossier dossierOf(String org, Long contactId) {
        return dossiers.findByContact(org, contactId).stream()
                .filter(d -> contactId.equals(conversion.personOf(d)))
                .findFirst()
                .orElse(null);
    }

    private static String phone(Dossier d) {
        return PhoneNumbers.variants(d.getLeadPhone()).stream()
                .min(String::compareTo)
                .orElse(d.getLeadPhone());
    }
}
