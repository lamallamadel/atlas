package com.example.backend.deals;

import com.example.backend.dto.WhatsAppTemplateOption;
import com.example.backend.dto.WhatsAppTemplateSendRequest;
import com.example.backend.entity.Dossier;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.people.CampaignSendEntity;
import com.example.backend.people.CampaignSendRepository;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.people.PhoneNumbers;
import com.example.backend.service.DossierWhatsAppTemplateService;
import com.example.backend.util.CurrentUser;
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
 * envoi qui échoue n'annule pas les autres. Chaque relance laisse une ligne dans l'historique de la
 * campagne.
 */
@Service
public class CampaignMessageService {

    static final int MAX_CONTACTS = 500;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate followDb;

    private record Recent(Set<Long> dossiers, Set<Long> leads, Set<Long> contacts) {
        boolean includes(Dossier d) {
            return dossiers.contains(d.getId())
                    || leads.contains(d.getLeadId())
                    || contacts.contains(d.getContactId());
        }
    }

    private Recent followed(String org) {
        var recent = new Recent(new HashSet<>(), new HashSet<>(), new HashSet<>());
        followDb.query(
                "select distinct d.id,d.lead_id,d.contact_id from follow_up_step s join follow_up_plan p on p.id=s.plan_id and p.org_id=s.org_id join outbound_message m on m.id=s.outbound_message_id and m.org_id=s.org_id join dossier d on d.id=p.dossier_id and d.org_id=p.org_id where p.org_id=? and m.status in ('SENT','DELIVERED') and m.sent_at>=?",
                rs -> {
                    recent.dossiers().add(rs.getLong(1));
                    if (rs.getObject(2) != null) recent.leads().add(rs.getLong(2));
                    if (rs.getObject(3) != null) recent.contacts().add(rs.getLong(3));
                },
                org,
                java.time.LocalDateTime.now().minusDays(7));
        return recent;
    }

    public record Reason(String text, int count) {}

    /**
     * @param example texte du premier message prêt
     */
    public record Audience(int total, int ready, String example, List<Reason> excluded) {}

    public record SendResult(int sent, int failed) {}

    private record Evaluation(Audience audience, List<Long> dossierIds) {}

    private final CampaignService campaigns;
    private final ContactRepository contacts;
    private final CampaignConsents consents;
    private final CampaignSendRepository sends;
    private final DossierWhatsAppTemplateService templates;

    public CampaignMessageService(
            CampaignService campaigns,
            ContactRepository contacts,
            CampaignConsents consents,
            CampaignSendRepository sends,
            DossierWhatsAppTemplateService templates) {
        this.campaigns = campaigns;
        this.contacts = contacts;
        this.consents = consents;
        this.sends = sends;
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
        int failed = e.dossierIds().size() - sent;
        sends.save(
                new CampaignSendEntity(
                        TenantContext.getOrgId(),
                        campaignId,
                        language,
                        sent,
                        failed,
                        CurrentUser.displayName().orElse(null)));
        return new SendResult(sent, failed);
    }

    /** Relances déjà envoyées, la plus récente d'abord. */
    public List<CampaignService.SendView> sends(Long campaignId) {
        CampaignService.requireManager();
        campaigns.require(campaignId);
        return sends.findTop20ByCampaignIdOrderByCreatedAtDescIdDesc(campaignId).stream()
                .map(CampaignService.SendView::of)
                .toList();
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
        var recent = followed(org);
        for (ContactEntity contact : found) {
            Dossier dossier = consents.dossierOf(org, contact.getId());
            String reason;
            if (dossier == null) {
                reason = "Aucun dossier dont il est le client principal.";
            } else if (recent.includes(dossier)) {
                reason = "Étape de suivi déjà envoyée dans les 7 derniers jours.";
            } else if (dossier.getLeadPhone() != null && !phones.add(phone(dossier))) {
                // Un couple partage souvent un téléphone : un seul message par numéro.
                reason = "Même numéro qu'un autre contact de la campagne.";
            } else {
                WhatsAppTemplateOption option =
                        templates.option(
                                dossier.getId(), WhatsAppTemplateCatalog.FOLLOW_UP, language);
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

    private static String phone(Dossier d) {
        return PhoneNumbers.variants(d.getLeadPhone()).stream()
                .min(String::compareTo)
                .orElse(d.getLeadPhone());
    }
}
