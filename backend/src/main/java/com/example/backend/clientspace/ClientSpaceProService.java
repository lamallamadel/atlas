package com.example.backend.clientspace;

import com.example.backend.clientspace.ClientSpaceViews.AppointmentRequest;
import com.example.backend.clientspace.ClientSpaceViews.CoHolder;
import com.example.backend.clientspace.ClientSpaceViews.LinkStatus;
import com.example.backend.clientspace.ClientSpaceViews.Message;
import com.example.backend.clientspace.ClientSpaceViews.ProView;
import com.example.backend.clientspace.ClientSpaceViews.SurveyResult;
import com.example.backend.deals.DealConversionService;
import com.example.backend.dto.AppointmentCreateRequest;
import com.example.backend.dto.AppointmentResponse;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.ClientAppointmentRequest;
import com.example.backend.entity.ClientAuthToken;
import com.example.backend.entity.ClientSatisfactionSurvey;
import com.example.backend.entity.ClientSecureMessage;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.ActivityVisibility;
import com.example.backend.entity.enums.AppointmentRequestStatus;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.TaskStatus;
import com.example.backend.people.ContactEntity;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.ClientAppointmentRequestRepository;
import com.example.backend.repository.ClientAuthTokenRepository;
import com.example.backend.repository.ClientSatisfactionSurveyRepository;
import com.example.backend.repository.ClientSecureMessageRepository;
import com.example.backend.repository.DocumentRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.TaskRepository;
import com.example.backend.security.DossierScope;
import com.example.backend.service.AppointmentService;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Onglet « Espace client » du dossier : envoyer ou retirer l'accès, répondre aux messages, traiter
 * les demandes de rendez-vous, demander un avis. Les lectures passent par les filtres de l'agence
 * (et du périmètre « mes dossiers ») via le dossier.
 */
@Service
public class ClientSpaceProService {

    static final String LINK = "LINK";
    static final String SURVEY_MANUAL = "MANUAL";
    static final String SURVEY_TITLE = "Votre avis sur notre accompagnement";
    private static final int MAX_BODY = 2000;
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);
    private static final DateTimeFormatter SLOT =
            DateTimeFormatter.ofPattern("EEEE d MMMM 'à' HH'h'mm", Locale.FRENCH);

    private final DossierRepository dossiers;
    private final ClientSpaceLinks links;
    private final ClientAuthTokenRepository tokens;
    private final ClientSecureMessageRepository messages;
    private final ClientAppointmentRequestRepository requests;
    private final ClientSatisfactionSurveyRepository surveys;
    private final DocumentRepository documents;
    private final TaskRepository tasks;
    private final AppointmentService appointments;
    private final ActivityRepository activities;
    private final ClientSpaceNotifier notifier;
    private final DealConversionService deals;

    public ClientSpaceProService(
            DossierRepository dossiers,
            ClientSpaceLinks links,
            ClientAuthTokenRepository tokens,
            ClientSecureMessageRepository messages,
            ClientAppointmentRequestRepository requests,
            ClientSatisfactionSurveyRepository surveys,
            DocumentRepository documents,
            TaskRepository tasks,
            AppointmentService appointments,
            ActivityRepository activities,
            ClientSpaceNotifier notifier,
            DealConversionService deals) {
        this.dossiers = dossiers;
        this.links = links;
        this.tokens = tokens;
        this.messages = messages;
        this.requests = requests;
        this.surveys = surveys;
        this.documents = documents;
        this.tasks = tasks;
        this.appointments = appointments;
        this.activities = activities;
        this.notifier = notifier;
        this.deals = deals;
    }

    @Transactional(readOnly = true)
    public ProView view(Long dossierId) {
        return view(dossier(dossierId));
    }

    /** Crée un nouveau lien (l'ancien cesse de marcher) et l'envoie, ou le rend seulement. */
    @Transactional
    public ProView invite(Long dossierId, String channel) {
        String ch = channel == null ? "" : channel.trim().toUpperCase(Locale.ROOT);
        if (!List.of(ClientSpaceNotifier.WHATSAPP, ClientSpaceNotifier.EMAIL, LINK).contains(ch)) {
            throw bad("Canal attendu : WHATSAPP, EMAIL ou LINK.");
        }
        Dossier d = dossier(dossierId);
        if (deals.isConfidential(d)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Ce propriétaire est confidentiel : Atlas ne lui ouvre pas d'espace client.");
        }
        LocalDateTime now = LocalDateTime.now();
        String token = links.newToken();
        LocalDateTime expiresAt = now.plusDays(links.validityDays());
        // Envoi d'abord : sans numéro ou sans accord, l'ancien lien reste valable.
        if (!LINK.equals(ch)) {
            notifier.invite(d, ch, links.url(token), expiresAt.format(DAY));
        }
        replaceActive(d, now);
        ClientAuthToken t = new ClientAuthToken();
        t.setToken(ClientSpaceLinks.hash(token));
        t.setTokenEncrypted(token);
        t.setOrgId(d.getOrgId());
        t.setDossierId(d.getId());
        // Un agent limité à ses dossiers voit l'adresse du lien : elle ne doit pas lui ouvrir ceux
        // d'un collègue.
        t.setContactId(DossierScope.isRestricted() ? null : deals.personOf(d));
        t.setExpiresAt(expiresAt);
        t.setChannel(ch);
        t.setCreatedBy(currentUser());
        tokens.save(t);
        note(
                d,
                LINK.equals(ch)
                        ? "Lien de l'espace client créé (à transmettre au client)."
                        : "Accès à l'espace client envoyé par "
                                + (ClientSpaceNotifier.WHATSAPP.equals(ch) ? "WhatsApp" : "e-mail")
                                + ".");
        return view(d);
    }

    @Transactional
    public ProView revoke(Long dossierId) {
        Dossier d = dossier(dossierId);
        if (revokeActive(d, LocalDateTime.now()) > 0) {
            note(d, "Accès à l'espace client retiré : l'ancien lien ne fonctionne plus.");
        }
        return view(d);
    }

    /**
     * Lien d'un cotitulaire, à transmettre par l'agent : Atlas ne lui écrit pas, l'accord du
     * dossier est celui du client principal. Le lien précédent de cette personne cesse de marcher.
     */
    @Transactional
    public ProView inviteCoHolder(Long dossierId, Long contactId) {
        Dossier d = dossier(dossierId);
        ContactEntity contact = coHolder(d, contactId);
        if (deals.isConfidential(d)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Le propriétaire de ce dossier est confidentiel : Atlas n'ouvre pas d'espace"
                            + " client.");
        }
        LocalDateTime now = LocalDateTime.now();
        revokeCoHolder(d, contactId, now);
        String token = links.newToken();
        ClientAuthToken t = new ClientAuthToken();
        t.setToken(ClientSpaceLinks.hash(token));
        t.setTokenEncrypted(token);
        t.setOrgId(d.getOrgId());
        t.setDossierId(d.getId());
        t.setContactId(contactId);
        t.setCoHolder(true);
        t.setExpiresAt(now.plusDays(links.validityDays()));
        t.setChannel(LINK);
        t.setCreatedBy(currentUser());
        tokens.saveAndFlush(t);
        note(d, "Accès en lecture à l'espace client créé pour " + label(contact) + ".");
        return view(d);
    }

    @Transactional
    public ProView revokeCoHolder(Long dossierId, Long contactId) {
        Dossier d = dossier(dossierId);
        ContactEntity contact = coHolder(d, contactId);
        if (revokeCoHolder(d, contactId, LocalDateTime.now())) {
            note(d, "Accès à l'espace client retiré à " + label(contact) + ".");
        }
        return view(d);
    }

    private boolean revokeCoHolder(Dossier d, Long contactId, LocalDateTime now) {
        ClientAuthToken t = links.ofCoHolder(d, contactId).orElse(null);
        if (t == null) {
            return false;
        }
        t.setRevokedAt(now);
        tokens.saveAndFlush(t);
        return true;
    }

    private ContactEntity coHolder(Dossier d, Long contactId) {
        return deals.coHolders(d).stream()
                .filter(c -> c.getId().equals(contactId))
                .findFirst()
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Cette personne n'est pas cotitulaire du dossier."));
    }

    private static String label(ContactEntity c) {
        return c.getDisplayName() == null || c.getDisplayName().isBlank()
                ? "un cotitulaire"
                : c.getDisplayName();
    }

    private List<CoHolder> coHolders(Dossier d) {
        if (deals.isConfidential(d)) {
            return List.of();
        }
        return deals.coHolders(d).stream()
                .map(
                        c -> {
                            ClientAuthToken t = links.ofCoHolder(d, c.getId()).orElse(null);
                            return new CoHolder(
                                    c.getId(),
                                    label(c),
                                    t == null || t.getTokenEncrypted() == null
                                            ? null
                                            : links.url(t.getTokenEncrypted()),
                                    t == null ? null : t.getExpiresAt(),
                                    t == null ? null : t.getLastUsedAt());
                        })
                .toList();
    }

    @Transactional
    public ProView reply(Long dossierId, String body) {
        Dossier d = dossier(dossierId);
        String text = body == null ? "" : body.strip();
        if (text.isEmpty() || text.length() > MAX_BODY) {
            throw bad("Le message doit faire entre 1 et " + MAX_BODY + " caractères.");
        }
        List<ClientSecureMessage> thread =
                messages.findByOrgIdAndDossierIdOrderByCreatedAtAsc(d.getOrgId(), d.getId());
        LocalDateTime now = LocalDateTime.now();
        thread.stream()
                .filter(m -> Boolean.TRUE.equals(m.getFromClient()) && m.getReadAt() == null)
                .forEach(m -> m.setReadAt(now));
        // Un seul avertissement tant que le client n'a pas lu la réponse précédente.
        boolean alreadyWaiting =
                thread.stream()
                        .anyMatch(
                                m ->
                                        !Boolean.TRUE.equals(m.getFromClient())
                                                && m.getReadAt() == null);
        ClientSecureMessage m = new ClientSecureMessage();
        m.setOrgId(d.getOrgId());
        m.setDossierId(d.getId());
        m.setFromClient(false);
        m.setEncryptedContent(text);
        m.setSenderId(currentUser());
        ClientSecureMessage saved = messages.save(m);
        if (!alreadyWaiting) {
            links.activeUrl(d)
                    .ifPresent(
                            url ->
                                    notifier.update(
                                            d,
                                            "Votre conseiller vous a répondu.",
                                            url,
                                            "client_space_reply_" + saved.getId()));
        }
        return view(d);
    }

    @Transactional
    public ProView markRead(Long dossierId) {
        Dossier d = dossier(dossierId);
        LocalDateTime now = LocalDateTime.now();
        messages.findByOrgIdAndDossierIdOrderByCreatedAtAsc(d.getOrgId(), d.getId()).stream()
                .filter(m -> Boolean.TRUE.equals(m.getFromClient()) && m.getReadAt() == null)
                .forEach(m -> m.setReadAt(now));
        return view(d);
    }

    /** Accepte la demande : crée le rendez-vous (horaire ajustable) et prévient le client. */
    @Transactional
    public ProView accept(
            Long dossierId,
            Long requestId,
            LocalDateTime start,
            LocalDateTime end,
            String location,
            String message,
            Boolean confirmOutsideHours) {
        Dossier d = dossier(dossierId);
        ClientAppointmentRequest r = pending(d, requestId);
        LocalDateTime s = start != null ? start : r.getProposedStartTime();
        LocalDateTime e = end != null ? end : r.getProposedEndTime();
        if (!e.isAfter(s)) {
            throw bad("La fin du rendez-vous doit suivre son début.");
        }
        AppointmentCreateRequest create = new AppointmentCreateRequest();
        create.setDossierId(d.getId());
        create.setStartTime(s);
        create.setEndTime(e);
        create.setLocation(
                location != null && !location.isBlank()
                        ? location.strip()
                        : r.getPreferredLocation());
        create.setAssignedTo(d.getAssignedTo());
        create.setNotes("Demandé par le client depuis son espace.");
        create.setStatus(AppointmentStatus.SCHEDULED);
        create.setConfirmOutsideHours(confirmOutsideHours);
        AppointmentResponse created = appointments.create(create);
        LocalDateTime now = LocalDateTime.now();
        r.setStatus(AppointmentRequestStatus.ACCEPTED);
        r.setAppointmentId(created.getId());
        r.setAgentResponse(trim(message));
        r.setRespondedAt(now);
        r.setRespondedBy(currentUser());
        closeTask(r);
        tellClient(
                d,
                "Votre rendez-vous du " + s.format(SLOT) + " est confirmé.",
                "client_space_request_" + r.getId());
        return view(d);
    }

    @Transactional
    public ProView decline(Long dossierId, Long requestId, String message) {
        Dossier d = dossier(dossierId);
        ClientAppointmentRequest r = pending(d, requestId);
        r.setStatus(AppointmentRequestStatus.DECLINED);
        r.setAgentResponse(trim(message));
        r.setRespondedAt(LocalDateTime.now());
        r.setRespondedBy(currentUser());
        closeTask(r);
        tellClient(
                d,
                "Votre conseiller ne peut pas vous recevoir au créneau demandé"
                        + (r.getAgentResponse() != null ? " : " + r.getAgentResponse() : ".")
                        + " Proposez-en un autre depuis votre espace.",
                "client_space_request_" + r.getId());
        return view(d);
    }

    /** Demande un avis au client (un seul avis en attente à la fois). */
    @Transactional
    public ProView requestSurvey(Long dossierId) {
        Dossier d = dossier(dossierId);
        boolean waiting =
                surveys
                        .findByOrgIdAndDossierIdOrderByCreatedAtDesc(d.getOrgId(), d.getId())
                        .stream()
                        .anyMatch(s -> s.getCompletedAt() == null);
        if (waiting) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Un avis est déjà demandé au client.");
        }
        if (links.active(d).isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Le client n'a pas d'accès à son espace : envoyez-le d'abord.");
        }
        ClientSatisfactionSurvey s = new ClientSatisfactionSurvey();
        s.setOrgId(d.getOrgId());
        s.setDossierId(d.getId());
        s.setTriggerType(SURVEY_MANUAL);
        ClientSatisfactionSurvey saved = surveys.save(s);
        tellClient(
                d,
                "Votre conseiller aimerait votre avis sur son accompagnement (une minute).",
                "client_space_survey_" + saved.getId());
        note(d, "Avis demandé au client dans son espace.");
        return view(d);
    }

    // ------------------------------------------------------------------ outils

    ProView view(Dossier d) {
        ClientAuthToken active = links.active(d).orElse(null);
        LinkStatus link =
                new LinkStatus(
                        active != null,
                        active == null
                                        || active.getTokenEncrypted() == null
                                        || (active.getContactId() != null
                                                && DossierScope.isRestricted())
                                ? null
                                : links.url(active.getTokenEncrypted()),
                        active == null ? null : active.getChannel(),
                        active == null ? null : active.getCreatedAt(),
                        active == null ? null : active.getCreatedBy(),
                        active == null ? null : active.getExpiresAt(),
                        active == null ? null : active.getLastUsedAt(),
                        d.getLeadPhone() != null && !d.getLeadPhone().isBlank(),
                        d.getLeadEmail() != null && !d.getLeadEmail().isBlank(),
                        notifier.whatsAppReady(d.getOrgId()));
        List<ClientSecureMessage> thread =
                messages.findByOrgIdAndDossierIdOrderByCreatedAtAsc(d.getOrgId(), d.getId());
        long unread =
                thread.stream()
                        .filter(
                                m ->
                                        Boolean.TRUE.equals(m.getFromClient())
                                                && m.getReadAt() == null)
                        .count();
        long shared =
                documents.findByDossierId(d.getId()).stream()
                        .filter(doc -> d.getOrgId().equals(doc.getOrgId()))
                        .filter(doc -> doc.isSharedWithClient())
                        .count();
        return new ProView(
                link,
                thread.stream().map(ClientSpaceProService::message).toList(),
                unread,
                requests
                        .findByOrgIdAndDossierIdOrderByCreatedAtDesc(d.getOrgId(), d.getId())
                        .stream()
                        .map(ClientSpaceProService::request)
                        .toList(),
                surveys
                        .findByOrgIdAndDossierIdOrderByCreatedAtDesc(d.getOrgId(), d.getId())
                        .stream()
                        .map(
                                s ->
                                        new SurveyResult(
                                                s.getId(),
                                                SURVEY_TITLE,
                                                s.getCreatedAt(),
                                                s.getCompletedAt(),
                                                s.getOverallRating(),
                                                s.getCommunicationRating(),
                                                s.getResponsivenessRating(),
                                                s.getProfessionalismRating(),
                                                s.getComments()))
                        .toList(),
                shared,
                coHolders(d));
    }

    static Message message(ClientSecureMessage m) {
        return new Message(
                m.getId(),
                Boolean.TRUE.equals(m.getFromClient()) ? "CLIENT" : "AGENT",
                m.getEncryptedContent(),
                m.getCreatedAt());
    }

    static AppointmentRequest request(ClientAppointmentRequest r) {
        return new AppointmentRequest(
                r.getId(),
                r.getProposedStartTime(),
                r.getProposedEndTime(),
                r.getNotes(),
                r.getStatus() == null ? null : r.getStatus().name(),
                r.getAgentResponse(),
                r.getAppointmentId(),
                r.getCreatedAt());
    }

    private Dossier dossier(Long id) {
        String orgId = TenantContext.getOrgId();
        return dossiers.findById(id)
                .filter(d -> orgId != null && orgId.equals(d.getOrgId()))
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Dossier introuvable."));
    }

    private ClientAppointmentRequest pending(Dossier d, Long requestId) {
        ClientAppointmentRequest r =
                requests.findById(requestId)
                        .filter(x -> d.getOrgId().equals(x.getOrgId()))
                        .filter(x -> d.getId().equals(x.getDossierId()))
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Demande introuvable."));
        if (r.getStatus() != AppointmentRequestStatus.PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Cette demande a déjà été traitée.");
        }
        return r;
    }

    private void closeTask(ClientAppointmentRequest r) {
        if (r.getTaskId() != null) {
            tasks.findById(r.getTaskId())
                    .filter(t -> r.getOrgId().equals(t.getOrgId()))
                    .filter(t -> t.getStatus() != TaskStatus.COMPLETED)
                    .ifPresent(
                            t -> {
                                t.setStatus(TaskStatus.COMPLETED);
                                t.setCompletedAt(LocalDateTime.now());
                            });
        }
    }

    private void tellClient(Dossier d, String news, String key) {
        links.activeUrl(d).ifPresent(url -> notifier.update(d, news, url, key));
    }

    /** Nouveau lien : seul l'ancien lien de ce dossier est remplacé. */
    private void replaceActive(Dossier d, LocalDateTime now) {
        links.opening(d).stream()
                .filter(t -> t.getDossierId().equals(d.getId()))
                .forEach(t -> t.setRevokedAt(now));
    }

    /** Accès retiré : tous les liens de la personne qui ouvrent ce dossier. */
    private int revokeActive(Dossier d, LocalDateTime now) {
        List<ClientAuthToken> open = links.opening(d);
        open.forEach(t -> t.setRevokedAt(now));
        return open.size();
    }

    private void note(Dossier d, String text) {
        ActivityEntity a = new ActivityEntity();
        a.setOrgId(d.getOrgId());
        a.setDossier(d);
        a.setType(ActivityType.NOTE);
        a.setVisibility(ActivityVisibility.INTERNAL);
        a.setContent(text);
        a.setMetadata(Map.of("kind", "CLIENT_SPACE"));
        LocalDateTime now = LocalDateTime.now();
        a.setCreatedAt(now);
        a.setUpdatedAt(now);
        ActivityEntity saved = activities.save(a);
        if (saved.getCreatedBy() == null) {
            saved.setCreatedBy(currentUser());
        }
    }

    private static String trim(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.strip();
        return t.length() > 1000 ? t.substring(0, 1000) : t;
    }

    static String currentUser() {
        String user = TenantContext.getUserId();
        if (user == null) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            user = auth != null ? auth.getName() : null;
        }
        return user;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
