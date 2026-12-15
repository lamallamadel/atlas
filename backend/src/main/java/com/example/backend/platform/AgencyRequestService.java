package com.example.backend.platform;

import com.example.backend.owner.PhoneNumbers;
import com.example.backend.platform.AgencyRequestEntity.Status;
import com.example.backend.util.CurrentUser;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Demandes d'ouverture d'agence : dépôt public, lecture et décision par l'équipe Atlas. */
@Service
public class AgencyRequestService {

    private static final Logger log = LoggerFactory.getLogger(AgencyRequestService.class);

    /** Texte de la case cochée, gardé avec la demande (loi 09-08). */
    static final String CONSENT_TEXT =
            "J'accepte que l'équipe Atlas Immobilier utilise ces informations pour étudier ma"
                    + " demande et me recontacter.";

    static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}");

    public record Submission(
            String agencyName,
            String city,
            String firstName,
            String lastName,
            String email,
            String phone,
            String teamSize,
            String message,
            Boolean consent) {}

    private final AgencyRequestRepository requests;

    AgencyRequestService(AgencyRequestRepository requests) {
        this.requests = requests;
    }

    /**
     * Une seule demande en attente par adresse. Le visiteur n'en sait rien : la réponse ne doit pas
     * révéler qu'une adresse a déjà écrit (R-PLT-14).
     */
    @Transactional
    public void submit(Submission s) {
        if (s == null || !Boolean.TRUE.equals(s.consent())) {
            throw PlatformErrors.bad(
                    "CONSENT_REQUIRED: cochez la case pour accepter d'être recontacté(e).");
        }
        AgencyRequestEntity request =
                new AgencyRequestEntity(
                        PlatformErrors.requireText(
                                s.agencyName(), 255, "NAME_REQUIRED: indiquez le nom de l'agence."),
                        PlatformErrors.requireText(
                                s.city(), 120, "CITY_REQUIRED: indiquez la ville."),
                        PlatformErrors.requireText(
                                s.firstName(), 120, "FIRST_NAME_REQUIRED: indiquez votre prénom."),
                        PlatformErrors.requireText(
                                s.lastName(), 120, "LAST_NAME_REQUIRED: indiquez votre nom."),
                        email(s.email()),
                        phone(s.phone()),
                        optional(s.teamSize(), 50),
                        optional(s.message(), 2000),
                        CONSENT_TEXT,
                        LocalDateTime.now());
        if (requests.existsByEmailAndStatus(request.getEmail(), Status.PENDING)) {
            log.info("Demande d'agence déjà en attente pour cette adresse : rien d'ajouté");
            return;
        }
        requests.save(request);
        log.info("Demande d'agence reçue : id={}", request.getId());
    }

    /** Les plus anciennes d'abord. */
    @Transactional(readOnly = true)
    public Page<AgencyRequestEntity> list(Status status, Pageable page) {
        return requests.search(status, page);
    }

    @Transactional(readOnly = true)
    public AgencyRequestEntity get(Long id) {
        return requests.findById(id).orElseThrow(AgencyRequestService::notFound);
    }

    @Transactional
    public AgencyRequestEntity reject(Long id, String reason) {
        String note = PlatformErrors.requireReason(reason);
        AgencyRequestEntity request = pending(id);
        request.decide(Status.REJECTED, note, null, CurrentUser.id().orElse(null));
        return requests.save(request);
    }

    /** Verrouille une demande encore en attente ; 409 si elle est déjà décidée. */
    AgencyRequestEntity pending(Long id) {
        AgencyRequestEntity request =
                requests.findForDecision(id).orElseThrow(AgencyRequestService::notFound);
        if (request.getStatus() != Status.PENDING) {
            throw PlatformErrors.conflict(
                    "REQUEST_ALREADY_DECIDED: cette demande a déjà été traitée.");
        }
        return request;
    }

    void accepted(AgencyRequestEntity request, String orgId) {
        request.decide(Status.ACCEPTED, null, orgId, CurrentUser.id().orElse(null));
        requests.save(request);
    }

    private static org.springframework.web.server.ResponseStatusException notFound() {
        return PlatformErrors.notFound("REQUEST_NOT_FOUND: demande introuvable.");
    }

    static String email(String raw) {
        String email = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (email.length() > 255 || !EMAIL.matcher(email).matches()) {
            throw PlatformErrors.bad("EMAIL_INVALID: indiquez une adresse e-mail valide.");
        }
        return email;
    }

    static String phone(String raw) {
        return PhoneNumbers.normalize(raw)
                .orElseThrow(
                        () ->
                                PlatformErrors.bad(
                                        "PHONE_INVALID: indiquez un numéro de téléphone valide."));
    }

    private static String optional(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }
}
