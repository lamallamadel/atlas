package com.example.backend.portal.assistant;

import com.example.backend.branding.AgencyBrand;
import com.example.backend.branding.AgencyBrandService;
import com.example.backend.dto.PortalLeadRequest;
import com.example.backend.entity.Annonce;
import com.example.backend.service.CustomDomainService;
import com.example.backend.service.PublicLeadService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Assistant du portail, lot 1 : version sans IA (recherche guidée, faits de la fiche, visite,
 * passage de main). Deux modes selon l'hôte de la page :
 *
 * <ul>
 *   <li>{@code ATLAS} sur le portail commun : l'assistant parle au nom d'Atlas, sur les annonces de
 *       toutes les agences et des particuliers ;
 *   <li>{@code AGENCY} sur le domaine propre et vérifié d'une agence : il ne parle que de ses
 *       annonces, et un passage de main sur l'annonce d'une autre agence est refusé.
 * </ul>
 *
 * <p>Aucun modèle de langue n'est appelé dans ce lot ({@code ai} vaut toujours {@code false}). La
 * conversation reste dans le navigateur du visiteur ; le serveur n'en reçoit le texte qu'avec son
 * accord et ses coordonnées, et l'écrit dans le dossier de l'agence de l'annonce.
 */
@Service
public class PortalAssistantService {

    public static final String MODE_ATLAS = "ATLAS";
    public static final String MODE_AGENCY = "AGENCY";
    public static final String REQUEST_TYPE = "ASSISTANT";

    /** Place laissée au texte de passage de main dans {@link PortalLeadRequest#getMessage()}. */
    static final int MESSAGE_MAX = 4000;

    public record AssistantConfig(
            boolean enabled, String mode, boolean ai, String agencyKey, String agencyName) {
        static AssistantConfig off() {
            return new AssistantConfig(false, null, false, null, null);
        }
    }

    public enum Speaker {
        VISITOR,
        ASSISTANT
    }

    public record Line(@NotNull Speaker from, @NotBlank @Size(max = 600) String text) {}

    /** Critères lus pendant la recherche guidée ; tous facultatifs. */
    public record Criteria(
            @Size(max = 10) String transaction,
            @Size(max = 100) String city,
            @Size(max = 100) String district,
            @PositiveOrZero Long budgetMax,
            @Min(0) @Max(20) Integer rooms) {}

    public record HandoffRequest(
            @NotNull Long annonceId,
            @NotBlank @Size(max = 255) String name,
            @Size(max = 50) String phone,
            @Email @Size(max = 255) String email,
            Boolean consent,
            @Size(max = 10) String language,
            @Valid Criteria criteria,
            @Size(max = 40) List<@Valid @NotNull Line> transcript) {}

    private final PortalAssistantSettings settings;
    private final CustomDomainService domains;
    private final AgencyBrandService brands;
    private final PublicLeadService leads;

    public PortalAssistantService(
            PortalAssistantSettings settings,
            CustomDomainService domains,
            AgencyBrandService brands,
            PublicLeadService leads) {
        this.settings = settings;
        this.domains = domains;
        this.brands = brands;
        this.leads = leads;
    }

    @Transactional(readOnly = true)
    public AssistantConfig config(String host) {
        if (!settings.enabled()) {
            return AssistantConfig.off();
        }
        return agencyOfDomain(host)
                .map(b -> new AssistantConfig(true, MODE_AGENCY, false, b.key(), b.name()))
                .orElseGet(() -> new AssistantConfig(true, MODE_ATLAS, false, null, null));
    }

    /**
     * Crée le dossier dans l'agence de l'annonce et renvoie le nom de l'annonceur montré au
     * visiteur (null pour un particulier).
     */
    @Transactional
    public String handoff(HandoffRequest request, String host, String ip, String userAgent) {
        if (!settings.enabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Annonce annonce =
                leads.findPublicAnnonce(request.annonceId())
                        .orElseThrow(PortalAssistantService::annonceNotFound);
        Optional<AgencyBrand> domainAgency = agencyOfDomain(host);
        if (domainAgency.isPresent() && !domainAgency.get().orgId().equals(annonce.getOrgId())) {
            // Sur le domaine d'une agence, l'assistant ne parle que de ses annonces.
            throw annonceNotFound();
        }
        PortalLeadRequest lead = new PortalLeadRequest();
        lead.setAnnonceId(annonce.getId());
        lead.setRequestType(REQUEST_TYPE);
        lead.setName(request.name());
        lead.setPhone(request.phone());
        lead.setEmail(request.email());
        lead.setConsent(request.consent());
        lead.setLanguage(request.language());
        lead.setMessage(handoffText(request.criteria(), request.transcript()));
        leads.createLead(lead, ip, userAgent, true);
        if ("OWNER".equals(annonce.getPublisherKind())) {
            return null;
        }
        return brands.brand(annonce.getOrgId()).map(AgencyBrand::name).orElse(null);
    }

    private Optional<AgencyBrand> agencyOfDomain(String host) {
        if (host == null || host.isBlank()) {
            return Optional.empty();
        }
        return domains.servedDomain(host).flatMap(m -> brands.brand(m.getOrgId()));
    }

    private static ResponseStatusException annonceNotFound() {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND, "ANNONCE_NOT_FOUND: cette annonce n'est plus disponible.");
    }

    /**
     * Texte de passage de main lu par l'agent : critères puis conversation. Les lignes viennent du
     * navigateur du visiteur ; trop longue, la conversation garde ses derniers échanges.
     */
    static String handoffText(Criteria criteria, List<Line> transcript) {
        StringBuilder head =
                new StringBuilder("Conversation avec l'assistant du portail (version sans IA).");
        String wanted = criteriaText(criteria);
        if (!wanted.isEmpty()) {
            head.append("\nRecherche : ").append(wanted).append('.');
        }
        List<String> lines = new ArrayList<>();
        if (transcript != null) {
            for (Line l : transcript) {
                if (l == null || l.text() == null || l.text().isBlank()) {
                    continue;
                }
                String who = l.from() == Speaker.VISITOR ? "Visiteur" : "Assistant";
                lines.add(who + " : " + l.text().strip().replaceAll("\\s+", " "));
            }
        }
        if (lines.isEmpty()) {
            return head.toString();
        }
        String intro = head + "\n\n";
        int room = MESSAGE_MAX - intro.length();
        List<String> kept = new ArrayList<>();
        int used = 0;
        for (int i = lines.size() - 1; i >= 0; i--) {
            int cost = lines.get(i).length() + 1;
            if (used + cost > room - 2) {
                break;
            }
            kept.add(0, lines.get(i));
            used += cost;
        }
        String body = String.join("\n", kept);
        return intro + (kept.size() < lines.size() ? "…\n" + body : body);
    }

    private static String criteriaText(Criteria c) {
        if (c == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        if ("SALE".equalsIgnoreCase(c.transaction())) {
            parts.add("achat");
        } else if ("RENT".equalsIgnoreCase(c.transaction())) {
            parts.add("location");
        }
        if (c.district() != null && !c.district().isBlank()) {
            parts.add(c.district().strip());
        }
        if (c.city() != null && !c.city().isBlank()) {
            parts.add(c.city().strip());
        }
        if (c.rooms() != null && c.rooms() > 0) {
            parts.add(c.rooms() + " pièces ou plus");
        }
        if (c.budgetMax() != null && c.budgetMax() > 0) {
            parts.add("budget jusqu'à " + c.budgetMax() + " MAD");
        }
        return String.join(", ", parts);
    }
}
