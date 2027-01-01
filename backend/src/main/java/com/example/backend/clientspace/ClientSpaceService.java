package com.example.backend.clientspace;

import com.example.backend.account.UserProfileRepository;
import com.example.backend.agenda.AgendaRules;
import com.example.backend.branding.AgencyBrand;
import com.example.backend.branding.AgencyBrandService;
import com.example.backend.clientspace.ClientSpaceViews.Agency;
import com.example.backend.clientspace.ClientSpaceViews.Agent;
import com.example.backend.clientspace.ClientSpaceViews.Appointment;
import com.example.backend.clientspace.ClientSpaceViews.ClientAccount;
import com.example.backend.clientspace.ClientSpaceViews.ClientView;
import com.example.backend.clientspace.ClientSpaceViews.Consent;
import com.example.backend.clientspace.ClientSpaceViews.Document;
import com.example.backend.clientspace.ClientSpaceViews.Listing;
import com.example.backend.clientspace.ClientSpaceViews.OtherDossier;
import com.example.backend.clientspace.ClientSpaceViews.Progress;
import com.example.backend.clientspace.ClientSpaceViews.Recommendation;
import com.example.backend.clientspace.ClientSpaceViews.Step;
import com.example.backend.clientspace.ClientSpaceViews.Survey;
import com.example.backend.clientspace.ClientSpaceViews.Update;
import com.example.backend.deals.AccountRepository;
import com.example.backend.dto.ConsentementCreateRequest;
import com.example.backend.dto.ConsentementUpdateRequest;
import com.example.backend.dto.PublicAnnonceResponse;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.ClientAppointmentRequest;
import com.example.backend.entity.ClientAuthToken;
import com.example.backend.entity.ClientSatisfactionSurvey;
import com.example.backend.entity.ClientSecureMessage;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.DocumentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.enums.ActivityVisibility;
import com.example.backend.entity.enums.AppointmentRequestStatus;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.TaskPriority;
import com.example.backend.entity.enums.TaskStatus;
import com.example.backend.mandate.OrgScope;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.CustomerContactEntity;
import com.example.backend.people.CustomerContactRepository;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.AnnonceDossierMatchRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.ClientAppointmentRequestRepository;
import com.example.backend.repository.ClientSatisfactionSurveyRepository;
import com.example.backend.repository.ClientSecureMessageRepository;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DocumentRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.TaskRepository;
import com.example.backend.service.AnnonceMediaService;
import com.example.backend.service.ConsentementService;
import com.example.backend.service.FileStorageStrategy;
import com.example.backend.service.PublicLeadService;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflow.FunnelStep;
import com.example.backend.workflow.DossierWorkflow.Stage;
import com.example.backend.workflow.DossierWorkflowResolver;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Espace client, ouvert par le lien personnel : suivre son dossier, lire les documents partagés,
 * écrire à son conseiller, demander un rendez-vous, voir les biens recommandés, donner son avis,
 * gérer ses accords. Toutes les lectures sont bornées au dossier et à l'organisation du lien.
 */
@Service
public class ClientSpaceService {

    static final String INTERESTED = "INTERESTED";
    static final String NOT_INTERESTED = "NOT_INTERESTED";
    private static final int MAX_BODY = 2000;
    private static final int MAX_MESSAGES_PER_DAY = 30;
    private static final int MAX_PENDING_REQUESTS = 3;
    private static final int MAX_RECOMMENDATIONS = 6;
    private static final DateTimeFormatter SLOT =
            DateTimeFormatter.ofPattern("EEEE d MMMM 'à' HH'h'mm", Locale.FRENCH);
    private static final List<ConsentementType> CONSENT_TYPES =
            List.of(ConsentementType.TRANSACTIONNEL, ConsentementType.MARKETING);

    /** Fichier partagé, lu depuis le stockage. */
    public record Download(String name, String contentType, Long size, InputStream data) {}

    private final ClientSpaceLinks links;
    private final DossierRepository dossiers;
    private final OrgScope orgScope;
    private final AgencyBrandService brands;
    private final TeamDirectoryService team;
    private final UserProfileRepository profiles;
    private final DossierWorkflowResolver workflows;
    private final AnnonceRepository annonces;
    private final AnnonceMediaService media;
    private final AppointmentRepository appointments;
    private final ActivityRepository activities;
    private final DocumentRepository documents;
    private final FileStorageStrategy storage;
    private final ClientSecureMessageRepository messages;
    private final ClientAppointmentRequestRepository requests;
    private final ClientSatisfactionSurveyRepository surveys;
    private final AnnonceDossierMatchRepository matches;
    private final ConsentementRepository consents;
    private final ConsentementService consentService;
    private final TaskRepository tasks;
    private final ClientSpaceNotifier notifier;
    private final CustomerContactRepository customerContacts;
    private final AccountRepository accounts;

    public ClientSpaceService(
            ClientSpaceLinks links,
            DossierRepository dossiers,
            OrgScope orgScope,
            AgencyBrandService brands,
            TeamDirectoryService team,
            UserProfileRepository profiles,
            DossierWorkflowResolver workflows,
            AnnonceRepository annonces,
            AnnonceMediaService media,
            AppointmentRepository appointments,
            ActivityRepository activities,
            DocumentRepository documents,
            FileStorageStrategy fileStorageStrategy,
            ClientSecureMessageRepository messages,
            ClientAppointmentRequestRepository requests,
            ClientSatisfactionSurveyRepository surveys,
            AnnonceDossierMatchRepository matches,
            ConsentementRepository consents,
            ConsentementService consentService,
            TaskRepository tasks,
            ClientSpaceNotifier notifier,
            CustomerContactRepository customerContacts,
            AccountRepository accounts) {
        this.links = links;
        this.dossiers = dossiers;
        this.orgScope = orgScope;
        this.brands = brands;
        this.team = team;
        this.profiles = profiles;
        this.workflows = workflows;
        this.annonces = annonces;
        this.media = media;
        this.appointments = appointments;
        this.activities = activities;
        this.documents = documents;
        this.storage = fileStorageStrategy;
        this.messages = messages;
        this.requests = requests;
        this.surveys = surveys;
        this.matches = matches;
        this.consents = consents;
        this.consentService = consentService;
        this.tasks = tasks;
        this.notifier = notifier;
        this.customerContacts = customerContacts;
        this.accounts = accounts;
    }

    /** Ouvre l'espace : les réponses du conseiller sont marquées lues. */
    @Transactional
    public ClientView view(String token, Long dossierId) {
        return within(
                token,
                dossierId,
                (link, d) -> {
                    LocalDateTime now = LocalDateTime.now();
                    if (link.getUsedAt() == null) {
                        link.setUsedAt(now);
                    }
                    link.setLastUsedAt(now);
                    if (link.isCoHolder()) {
                        return build(link, d);
                    }
                    messages
                            .findByOrgIdAndDossierIdOrderByCreatedAtAsc(d.getOrgId(), d.getId())
                            .stream()
                            .filter(m -> !Boolean.TRUE.equals(m.getFromClient()))
                            .filter(m -> m.getReadAt() == null)
                            .forEach(m -> m.setReadAt(now));
                    return build(link, d);
                });
    }

    @Transactional
    public ClientView sendMessage(String token, Long dossierId, String body) {
        return write(
                token,
                dossierId,
                (link, d) -> {
                    String text = body == null ? "" : body.strip();
                    if (text.isEmpty() || text.length() > MAX_BODY) {
                        throw bad(
                                "Votre message doit faire entre 1 et " + MAX_BODY + " caractères.");
                    }
                    List<ClientSecureMessage> thread =
                            messages.findByOrgIdAndDossierIdOrderByCreatedAtAsc(
                                    d.getOrgId(), d.getId());
                    LocalDateTime since = LocalDateTime.now().minusDays(1);
                    long today =
                            thread.stream()
                                    .filter(m -> Boolean.TRUE.equals(m.getFromClient()))
                                    .filter(m -> m.getCreatedAt().isAfter(since))
                                    .count();
                    if (today >= MAX_MESSAGES_PER_DAY) {
                        throw new ResponseStatusException(
                                HttpStatus.TOO_MANY_REQUESTS,
                                "Vous avez envoyé beaucoup de messages aujourd'hui : appelez votre"
                                        + " conseiller si c'est urgent.");
                    }
                    boolean alreadyUnread =
                            thread.stream()
                                    .anyMatch(
                                            m ->
                                                    Boolean.TRUE.equals(m.getFromClient())
                                                            && m.getReadAt() == null);
                    ClientSecureMessage m = new ClientSecureMessage();
                    m.setOrgId(d.getOrgId());
                    m.setDossierId(d.getId());
                    m.setFromClient(true);
                    m.setEncryptedContent(text);
                    messages.save(m);
                    if (!alreadyUnread) {
                        notifier.agent(d, "Message de " + clientName(d), excerpt(text, 200));
                    }
                    return build(link, d);
                });
    }

    /** Demande de rendez-vous : une tâche pour l'agent, qui accepte ou refuse. */
    @Transactional
    public ClientView requestAppointment(
            String token,
            Long dossierId,
            LocalDateTime start,
            LocalDateTime end,
            String location,
            String notes) {
        return write(
                token,
                dossierId,
                (link, d) -> {
                    LocalDateTime now = LocalDateTime.now();
                    if (start == null || end == null || !end.isAfter(start)) {
                        throw bad("Indiquez un début et une fin, la fin après le début.");
                    }
                    if (start.isBefore(now.plusHours(1))) {
                        throw bad("Proposez un créneau au moins une heure à l'avance.");
                    }
                    if (d.getStatus() == DossierStatus.LOST) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Votre dossier est clôturé : écrivez à votre conseiller pour"
                                        + " reprendre votre projet.");
                    }
                    // Mêmes limites que l'agenda de l'agence, sinon le conseiller ne pourrait
                    // pas accepter.
                    try {
                        AgendaRules.checkAppointment(start, end, now, false);
                    } catch (ResponseStatusException e) {
                        throw bad(
                                "Proposez un créneau de 4 h au plus, du lundi au samedi entre 9 h"
                                        + " et 19 h, dans les 3 prochains mois.");
                    }
                    long pending =
                            requests
                                    .findByOrgIdAndDossierIdOrderByCreatedAtDesc(
                                            d.getOrgId(), d.getId())
                                    .stream()
                                    .filter(r -> r.getStatus() == AppointmentRequestStatus.PENDING)
                                    .count();
                    if (pending >= MAX_PENDING_REQUESTS) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Vous avez déjà "
                                        + MAX_PENDING_REQUESTS
                                        + " demandes en attente : votre conseiller va vous"
                                        + " répondre.");
                    }
                    ClientAppointmentRequest r = new ClientAppointmentRequest();
                    r.setOrgId(d.getOrgId());
                    r.setDossierId(d.getId());
                    r.setProposedStartTime(start);
                    r.setProposedEndTime(end);
                    r.setPreferredLocation(clip(location, 500));
                    r.setNotes(clip(notes, 1000));
                    r.setStatus(AppointmentRequestStatus.PENDING);
                    String when = start.format(SLOT);
                    TaskEntity t = new TaskEntity();
                    t.setOrgId(d.getOrgId());
                    t.setDossierId(d.getId());
                    t.setAssignedTo(d.getAssignedTo());
                    t.setTitle(
                            clip("Rendez-vous demandé par " + clientName(d) + " : " + when, 255));
                    t.setDescription(
                            "Demande faite depuis l'espace client. Acceptez-la ou proposez un"
                                    + " autre créneau dans l'onglet Espace client du dossier.");
                    t.setDueDate(start.isBefore(now.plusDays(1)) ? start : now.plusDays(1));
                    t.setPriority(TaskPriority.HIGH);
                    t.setStatus(TaskStatus.TODO);
                    r.setTaskId(tasks.save(t).getId());
                    requests.save(r);
                    notifier.agent(
                            d,
                            "Rendez-vous demandé par " + clientName(d),
                            "Créneau souhaité : "
                                    + when
                                    + (r.getNotes() != null
                                            ? ". « " + excerpt(r.getNotes(), 150) + " »"
                                            : "."));
                    return build(link, d);
                });
    }

    @Transactional
    public ClientView cancelRequest(String token, Long dossierId, Long requestId) {
        return write(
                token,
                dossierId,
                (link, d) -> {
                    ClientAppointmentRequest r =
                            requests.findById(requestId)
                                    .filter(x -> d.getOrgId().equals(x.getOrgId()))
                                    .filter(x -> d.getId().equals(x.getDossierId()))
                                    .orElseThrow(() -> notFound("Demande introuvable."));
                    if (r.getStatus() == AppointmentRequestStatus.PENDING) {
                        r.setStatus(AppointmentRequestStatus.CANCELLED);
                        r.setRespondedAt(LocalDateTime.now());
                        if (r.getTaskId() != null) {
                            tasks.findById(r.getTaskId())
                                    .filter(x -> d.getOrgId().equals(x.getOrgId()))
                                    .filter(
                                            x ->
                                                    x.getStatus() == TaskStatus.TODO
                                                            || x.getStatus()
                                                                    == TaskStatus.IN_PROGRESS)
                                    .ifPresent(x -> x.setStatus(TaskStatus.CANCELLED));
                        }
                    }
                    return build(link, d);
                });
    }

    @Transactional(readOnly = true)
    public Download document(String token, Long dossierId, Long documentId) {
        return within(
                token,
                dossierId,
                (link, d) -> {
                    DocumentEntity doc =
                            documents
                                    .findById(documentId)
                                    .filter(x -> d.getOrgId().equals(x.getOrgId()))
                                    .filter(x -> d.getId().equals(x.getDossierId()))
                                    .filter(DocumentEntity::isSharedWithClient)
                                    .orElseThrow(() -> notFound("Document introuvable."));
                    return new Download(
                            doc.getFileName(),
                            doc.getContentType() != null
                                    ? doc.getContentType()
                                    : "application/octet-stream",
                            doc.getFileSize(),
                            storage.retrieve(doc.getStoragePath()));
                });
    }

    /** « Ça m'intéresse » / « Pas pour moi » sur un bien recommandé : l'agent est prévenu. */
    @Transactional
    public ClientView recommendationInterest(
            String token, Long dossierId, Long annonceId, boolean interested) {
        return write(
                token,
                dossierId,
                (link, d) -> {
                    AnnonceDossierMatch m =
                            matches.findByOrgIdAndDossierIdAndAnnonceId(
                                            d.getOrgId(), d.getId(), annonceId)
                                    .filter(
                                            x ->
                                                    !AnnonceDossierMatch.STATUS_DISMISSED.equals(
                                                            x.getStatus()))
                                    .orElseThrow(() -> notFound("Bien introuvable."));
                    Annonce a =
                            annonces.findById(annonceId)
                                    .filter(PublicLeadService::isPubliclyVisible)
                                    .orElseThrow(() -> notFound("Bien introuvable."));
                    String intent = interested ? "INTERESSE" : "PAS_INTERESSE";
                    if (!intent.equals(m.getReplyIntent())) {
                        LocalDateTime now = LocalDateTime.now();
                        m.closeFollowUp(now);
                        m.setReplyIntent(intent);
                        m.setReplyAt(now);
                        m.setReplyExcerpt(
                                interested
                                        ? "Depuis l'espace client : ce bien m'intéresse."
                                        : "Depuis l'espace client : pas pour moi.");
                        m.setReplyMessageId(null);
                        notifier.agent(
                                d,
                                clientName(d)
                                        + (interested
                                                ? " est intéressé(e)"
                                                : " n'est pas intéressé(e)")
                                        + " — "
                                        + a.getTitle(),
                                interested
                                        ? "Le client aimerait en savoir plus ou visiter ce bien."
                                        : "Le client a écarté ce bien dans son espace.");
                    }
                    return build(link, d);
                });
    }

    @Transactional
    public ClientView answerSurvey(
            String token,
            Long dossierId,
            Long surveyId,
            Integer overall,
            Integer communication,
            Integer responsiveness,
            Integer professionalism,
            String comments) {
        return write(
                token,
                dossierId,
                (link, d) -> {
                    ClientSatisfactionSurvey s =
                            surveys.findById(surveyId)
                                    .filter(x -> d.getOrgId().equals(x.getOrgId()))
                                    .filter(x -> d.getId().equals(x.getDossierId()))
                                    .orElseThrow(() -> notFound("Questionnaire introuvable."));
                    if (s.getCompletedAt() != null) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT, "Vous avez déjà donné votre avis. Merci !");
                    }
                    if (!rating(overall, true)
                            || !rating(communication, false)
                            || !rating(responsiveness, false)
                            || !rating(professionalism, false)) {
                        throw bad("Chaque note va de 1 à 5 ; la note générale est obligatoire.");
                    }
                    s.setOverallRating(overall);
                    s.setCommunicationRating(communication);
                    s.setResponsivenessRating(responsiveness);
                    s.setProfessionalismRating(professionalism);
                    s.setComments(clip(comments, 2000));
                    s.setCompletedAt(LocalDateTime.now());
                    notifier.agent(
                            d,
                            "Avis de " + clientName(d) + " : " + overall + "/5",
                            s.getComments() != null
                                    ? "« " + excerpt(s.getComments(), 200) + " »"
                                    : "Le client a répondu au questionnaire.");
                    return build(link, d);
                });
    }

    /** Le client donne ou retire son accord ; la preuve (date, IP, navigateur) est gardée. */
    @Transactional
    public ClientView setConsent(
            String token,
            Long dossierId,
            String channel,
            String type,
            boolean granted,
            String ip,
            String userAgent) {
        return write(
                token,
                dossierId,
                (link, d) -> {
                    ConsentementChannel ch = parse(ConsentementChannel.class, channel);
                    ConsentementType ty = parse(ConsentementType.class, type);
                    if (!consentChannels(d).contains(ch) || !CONSENT_TYPES.contains(ty)) {
                        throw bad("Accord non modifiable depuis l'espace client.");
                    }
                    Optional<ConsentementEntity> latest =
                            consents
                                    .findByDossierIdAndChannelAndConsentTypeOrderByUpdatedAtDesc(
                                            d.getId(), ch, ty)
                                    .stream()
                                    .findFirst();
                    boolean current =
                            latest.map(c -> c.getStatus() == ConsentementStatus.GRANTED)
                                    .orElse(false);
                    if (current == granted) {
                        return build(link, d);
                    }
                    Map<String, Object> meta = new LinkedHashMap<>();
                    meta.put("source", ConsentementService.SOURCE_CLIENT_LINK);
                    meta.put("via", "CLIENT_SPACE");
                    meta.put("ipAddress", ip != null ? ip : "inconnue");
                    if (userAgent != null) {
                        meta.put("userAgent", clip(userAgent, 300));
                    }
                    LocalDateTime now = LocalDateTime.now();
                    if (granted) {
                        meta.put("optInTimestamp", now.toString());
                        meta.put("doubleOptInConfirmed", true);
                        // Le libellé de l'interrupteur que le client a basculé (SF-31,
                        // EX-QDD-030) ; un retrait garde la preuve de l'accord d'origine.
                        com.example.backend.service.ConsentProof.put(
                                meta,
                                com.example.backend.service.ConsentProof.clientSpace(ch, ty),
                                com.example.backend.service.ConsentProof.CLIENT_SPACE_VERSION,
                                com.example.backend.service.ConsentProof.FR);
                        ConsentementCreateRequest create = new ConsentementCreateRequest();
                        create.setDossierId(d.getId());
                        create.setChannel(ch);
                        create.setConsentType(ty);
                        create.setStatus(ConsentementStatus.GRANTED);
                        create.setMeta(meta);
                        consentService.create(create);
                    } else {
                        meta.put("revokedAt", now.toString());
                        ConsentementUpdateRequest update = new ConsentementUpdateRequest();
                        update.setChannel(ch);
                        update.setStatus(ConsentementStatus.REVOKED);
                        update.setMeta(meta);
                        consentService.update(latest.get().getId(), update);
                    }
                    return build(link, d);
                });
    }

    // ------------------------------------------------------------------ vue

    private ClientView build(ClientAuthToken link, Dossier d) {
        boolean reader = link.isCoHolder();
        LocalDateTime now = LocalDateTime.now();
        String orgId = d.getOrgId();
        Annonce annonce =
                d.getAnnonceId() == null
                        ? null
                        : annonces.findById(d.getAnnonceId())
                                .filter(a -> orgId.equals(a.getOrgId()))
                                .orElse(null);
        List<Appointment> upcoming =
                appointments.findByDossier_Id(d.getId()).stream()
                        .filter(a -> orgId.equals(a.getOrgId()))
                        .filter(a -> !AppointmentStatus.NOT_HELD.contains(a.getStatus()))
                        .filter(a -> a.getEndTime() != null && a.getEndTime().isAfter(now))
                        .sorted(Comparator.comparing(AppointmentEntity::getStartTime))
                        .map(
                                a ->
                                        new Appointment(
                                                a.getId(),
                                                a.getStartTime(),
                                                a.getEndTime(),
                                                a.getLocation(),
                                                a.getStatus().name()))
                        .toList();
        List<Update> updates =
                activities
                        .findByDossierIdAndVisibilityOrderByCreatedAtDesc(
                                d.getId(), ActivityVisibility.CLIENT_VISIBLE)
                        .stream()
                        .filter(a -> orgId.equals(a.getOrgId()))
                        .filter(a -> a.getContent() != null && !a.getContent().isBlank())
                        .limit(20)
                        .map(a -> new Update(a.getCreatedAt(), a.getContent()))
                        .toList();
        List<Document> docs =
                documents.findByDossierId(d.getId()).stream()
                        .filter(x -> orgId.equals(x.getOrgId()))
                        .filter(DocumentEntity::isSharedWithClient)
                        .sorted(
                                Comparator.comparing(
                                        DocumentEntity::getCreatedAt,
                                        Comparator.nullsLast(Comparator.reverseOrder())))
                        .map(
                                x ->
                                        new Document(
                                                x.getId(),
                                                x.getFileName(),
                                                x.getContentType(),
                                                x.getFileSize(),
                                                x.getCreatedAt()))
                        .toList();
        return new ClientView(
                reader
                        ? links.coHolder(link, d).map(ClientSpaceService::firstName).orElse("")
                        : ClientSpaceNotifier.firstName(d),
                agency(orgId),
                agent(d),
                progress(d),
                annonce == null ? null : listing(annonce),
                upcoming,
                updates,
                docs,
                reader
                        ? List.of()
                        : messages
                                .findByOrgIdAndDossierIdOrderByCreatedAtAsc(orgId, d.getId())
                                .stream()
                                .map(ClientSpaceProService::message)
                                .toList(),
                reader
                        ? List.of()
                        : requests
                                .findByOrgIdAndDossierIdOrderByCreatedAtDesc(orgId, d.getId())
                                .stream()
                                .map(ClientSpaceProService::request)
                                .toList(),
                reader ? List.of() : recommendations(d, annonce),
                reader
                        ? List.of()
                        : surveys
                                .findByOrgIdAndDossierIdOrderByCreatedAtDesc(orgId, d.getId())
                                .stream()
                                .filter(s -> s.getCompletedAt() == null)
                                .map(
                                        s ->
                                                new Survey(
                                                        s.getId(),
                                                        ClientSpaceProService.SURVEY_TITLE,
                                                        s.getCreatedAt()))
                                .toList(),
                reader ? List.of() : consentView(d),
                link.getExpiresAt(),
                dossiersOf(link, d),
                accountsOf(link),
                reader);
    }

    private static String firstName(ContactEntity c) {
        String name =
                c.getFirstName() != null && !c.getFirstName().isBlank()
                        ? c.getFirstName()
                        : c.getDisplayName();
        return name == null || name.isBlank() ? "" : name.strip().split("\\s+")[0];
    }

    private Agency agency(String orgId) {
        AgencyBrand b = brands.brand(orgId).orElse(null);
        if (b == null) {
            return new Agency(notifier.agencyName(orgId), null, null, null, null, null);
        }
        return new Agency(b.name(), b.logoPath(), b.phone(), b.email(), b.website(), b.path());
    }

    private Agent agent(Dossier d) {
        String userId = d.getAssignedTo();
        if (userId == null || userId.isBlank()) {
            return null;
        }
        String name = d.getAssignedToName();
        String email = null;
        try {
            Optional<TeamMemberResponse> m = team.team(d.getOrgId()).find(userId);
            if (m.isPresent()) {
                name = m.get().name() != null ? m.get().name() : name;
                email = m.get().email();
            }
        } catch (RuntimeException e) {
            // annuaire indisponible : le nom enregistré sur le dossier suffit
        }
        String phone =
                profiles.findByOrgIdAndUserId(d.getOrgId(), userId)
                        .map(p -> p.getPhone())
                        .filter(p -> p != null && !p.isBlank())
                        .orElse(null);
        if (name == null || name.isBlank()) {
            name = "Votre conseiller";
        }
        return new Agent(name, phone, email);
    }

    Progress progress(Dossier d) {
        String caseType = d.getCaseType();
        boolean mandate = caseType != null && caseType.startsWith("CRM_MANDATE_");
        String kind =
                switch (caseType == null ? "" : caseType) {
                    case "CRM_LEAD_BUY" -> "Projet d'achat";
                    case "CRM_LEAD_RENT" -> "Projet de location";
                    case "CRM_MANDATE_SALE" -> "Vente de votre bien";
                    case "CRM_MANDATE_RENT" -> "Mise en location de votre bien";
                    default -> "Votre projet immobilier";
                };
        Optional<DossierWorkflow> wf = workflows.resolve(d.getOrgId(), caseType);
        DossierWorkflow.State state = wf.flatMap(w -> w.state(d.getStatusCode())).orElse(null);
        List<FunnelStep> present = new ArrayList<>();
        if (wf.isPresent()) {
            for (String code : wf.get().stateCodes()) {
                wf.get()
                        .state(code)
                        .map(DossierWorkflow.State::funnelStep)
                        .filter(Objects::nonNull)
                        .filter(s -> !present.contains(s))
                        .ifPresent(present::add);
            }
            present.sort(Comparator.naturalOrder());
        }
        if (present.isEmpty()) {
            present.addAll(
                    List.of(
                            FunnelStep.NEW,
                            FunnelStep.QUALIFICATION,
                            FunnelStep.VISIT,
                            FunnelStep.CLOSING));
        }
        Stage stage = state == null ? Stage.OPEN : state.stage();
        FunnelStep current =
                state == null || state.funnelStep() == null ? FunnelStep.NEW : state.funnelStep();
        List<Step> steps = new ArrayList<>();
        for (FunnelStep s : present) {
            String st;
            if (stage == Stage.WON) {
                st = "DONE";
            } else if (stage == Stage.LOST) {
                st = s.compareTo(current) < 0 ? "DONE" : "TODO";
            } else {
                int cmp = s.compareTo(current);
                st = cmp < 0 ? "DONE" : cmp == 0 ? "CURRENT" : "TODO";
            }
            steps.add(new Step(stepLabel(s, mandate, caseType), st));
        }
        String headline =
                "CRM_VISIT_PLANNED".equals(d.getStatusCode()) && !visitAhead(d)
                        ? "Votre conseiller organise vos visites"
                        : headline(
                                d.getStatusCode(),
                                stage,
                                current,
                                mandate,
                                caseType != null && caseType.endsWith("_RENT"));
        return new Progress(kind, headline, stage.name(), steps);
    }

    /** Une visite annulée ou passée ne fait pas reculer l'étape, mais n'est plus « prévue ». */
    private boolean visitAhead(Dossier d) {
        LocalDateTime now = LocalDateTime.now();
        return appointments.findByDossier_Id(d.getId()).stream()
                .anyMatch(
                        a ->
                                AppointmentStatus.PLANNED.contains(a.getStatus())
                                        && a.getEndTime() != null
                                        && a.getEndTime().isAfter(now));
    }

    static String stepLabel(FunnelStep s, boolean mandate, String caseType) {
        boolean rent = caseType != null && caseType.endsWith("_RENT");
        return switch (s) {
            case NEW -> mandate ? "Mandat" : "Demande reçue";
            case QUALIFICATION ->
                    mandate ? (rent ? "Bien en location" : "Bien en vente") : "Projet précisé";
            case VISIT -> "Visites";
            case OFFER -> rent ? "Candidature" : "Offre";
            case CLOSING -> rent ? "Bail" : "Signature";
        };
    }

    static String headline(
            String code, Stage stage, FunnelStep step, boolean mandate, boolean rent) {
        if (stage == Stage.WON) {
            return "Affaire conclue";
        }
        if (stage == Stage.LOST) {
            return "Dossier clôturé";
        }
        return switch (code == null ? "" : code) {
            case "CRM_NEW" -> "Votre demande est bien reçue";
            case "CRM_QUALIFYING" -> "Votre conseiller étudie votre projet";
            case "CRM_QUALIFIED" -> "Votre projet est précisé : la recherche est lancée";
            case "CRM_VISIT_PLANNED" -> "Une visite est prévue";
            case "CRM_MANDATE_PENDING" -> "Votre mandat est en préparation";
            case "CRM_MANDATE_SIGNED" -> "Votre mandat est signé";
            case "CRM_LISTED" ->
                    rent
                            ? "Votre bien est proposé aux locataires"
                            : "Votre bien est proposé aux acquéreurs";
            case "CRM_VISIT_DONE" -> "Une visite a eu lieu";
            case "CRM_OFFER_RECEIVED" -> "Une offre a été reçue";
            case "CRM_NEGOTIATION" -> "Négociation en cours";
            case "CRM_COMPROMISE_SIGNED" ->
                    rent ? "Bail en cours de signature" : "Compromis signé : en route vers l'acte";
            case "CRM_APPLICATION_RECEIVED" -> "Une candidature a été reçue";
            case "CRM_APPLICATION_COMPLETE" -> "Le dossier du candidat est complet";
            case "CRM_LANDLORD_APPROVED" -> "Locataire retenu : bail en cours de signature";
            case "CRM_LEASE_SIGNED" -> "Le bail est signé";
            default ->
                    switch (step) {
                        case NEW ->
                                mandate
                                        ? "Votre mandat est en préparation"
                                        : "Votre demande est bien reçue";
                        case QUALIFICATION -> "Votre dossier avance";
                        case VISIT -> "Étape des visites";
                        case OFFER -> rent ? "Étape de la candidature" : "Étape de l'offre";
                        case CLOSING -> rent ? "Étape du bail" : "Étape de la signature";
                    };
        };
    }

    private Listing listing(Annonce a) {
        List<Long> uploaded =
                media.uploadedPhotoIds(List.of(a.getId())).getOrDefault(a.getId(), List.of());
        PublicAnnonceResponse p = PublicAnnonceResponse.from(a, uploaded);
        boolean published = PublicLeadService.isPubliclyVisible(a);
        // Le portail ne sert plus les photos importées d'une annonce retirée.
        String photo =
                p.photos().stream()
                        .filter(u -> published || !u.startsWith("/api/"))
                        .findFirst()
                        .orElse(null);
        return new Listing(
                a.getId(),
                a.getTitle(),
                a.getCity(),
                a.getPrice(),
                a.getCurrency(),
                a.getSurface(),
                a.getType() == null ? null : a.getType().name(),
                photo,
                published);
    }

    private List<Recommendation> recommendations(Dossier d, Annonce own) {
        List<AnnonceDossierMatch> found =
                matches
                        .findByOrgIdAndDossierIdOrderByScoreDescIdAsc(d.getOrgId(), d.getId())
                        .stream()
                        .filter(m -> !AnnonceDossierMatch.STATUS_DISMISSED.equals(m.getStatus()))
                        .filter(m -> own == null || !own.getId().equals(m.getAnnonceId()))
                        .toList();
        if (found.isEmpty()) {
            return List.of();
        }
        Map<Long, Annonce> byId =
                annonces
                        .findAllById(found.stream().map(AnnonceDossierMatch::getAnnonceId).toList())
                        .stream()
                        .filter(a -> d.getOrgId().equals(a.getOrgId()))
                        .filter(PublicLeadService::isPubliclyVisible)
                        .collect(
                                java.util.stream.Collectors.toMap(
                                        Annonce::getId, Function.identity()));
        return found.stream()
                .filter(m -> byId.containsKey(m.getAnnonceId()))
                .limit(MAX_RECOMMENDATIONS)
                .map(
                        m ->
                                new Recommendation(
                                        listing(byId.get(m.getAnnonceId())),
                                        m.getScore(),
                                        m.getReasons() == null ? List.of() : m.getReasons(),
                                        "INTERESSE".equals(m.getReplyIntent())
                                                        || "VISITE".equals(m.getReplyIntent())
                                                ? INTERESTED
                                                : "PAS_INTERESSE".equals(m.getReplyIntent())
                                                        ? NOT_INTERESTED
                                                        : null))
                .toList();
    }

    private static List<ConsentementChannel> consentChannels(Dossier d) {
        List<ConsentementChannel> out = new ArrayList<>();
        if (d.getLeadPhone() != null && !d.getLeadPhone().isBlank()) {
            out.add(ConsentementChannel.WHATSAPP);
            out.add(ConsentementChannel.SMS);
        }
        if (d.getLeadEmail() != null && !d.getLeadEmail().isBlank()) {
            out.add(ConsentementChannel.EMAIL);
        }
        return out;
    }

    private List<Consent> consentView(Dossier d) {
        List<ConsentementEntity> all = consents.findByDossierIdOrderByUpdatedAtDesc(d.getId());
        List<Consent> out = new ArrayList<>();
        for (ConsentementChannel ch : consentChannels(d)) {
            for (ConsentementType ty : CONSENT_TYPES) {
                boolean granted =
                        all.stream()
                                .filter(c -> d.getOrgId().equals(c.getOrgId()))
                                .filter(c -> c.getChannel() == ch && c.getConsentType() == ty)
                                .findFirst()
                                .map(c -> c.getStatus() == ConsentementStatus.GRANTED)
                                .orElse(false);
                out.add(new Consent(ch.name(), ty.name(), granted));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ outils

    private interface Work<T> {
        T apply(ClientAuthToken link, Dossier dossier);
    }

    /**
     * Résout le lien, choisit le dossier demandé parmi ceux qu'il ouvre (le sien par défaut), puis
     * travaille dans l'organisation du dossier.
     */
    private <T> T within(String token, Long dossierId, Work<T> work) {
        ClientAuthToken link = links.resolve(token);
        Dossier home =
                dossiers.findById(link.getDossierId())
                        .filter(x -> link.getOrgId().equals(x.getOrgId()))
                        .orElseThrow(ClientSpaceLinks::invalid);
        return orgScope.as(
                link.getOrgId(),
                () -> {
                    Dossier d =
                            dossierId == null || dossierId.equals(home.getId())
                                    ? home
                                    : links.dossiersOf(link, home).stream()
                                            .filter(x -> x.getId().equals(dossierId))
                                            .findFirst()
                                            .orElseThrow(() -> notFound("Dossier introuvable."));
                    if (link.isCoHolder() && links.coHolder(link, d).isEmpty()) {
                        throw ClientSpaceLinks.invalid();
                    }
                    return work.apply(link, d);
                });
    }

    /** Action du client : un cotitulaire lit seulement. */
    private <T> T write(String token, Long dossierId, Work<T> work) {
        return within(
                token,
                dossierId,
                (link, d) -> {
                    if (link.isCoHolder()) {
                        throw new ResponseStatusException(
                                HttpStatus.FORBIDDEN,
                                "Votre accès permet de suivre le dossier. Pour le reste, contactez"
                                        + " votre conseiller.");
                    }
                    return work.apply(link, d);
                });
    }

    /** Dossiers ouverts par le lien, du plus récent au plus ancien ; vide s'il n'y en a qu'un. */
    private List<OtherDossier> dossiersOf(ClientAuthToken link, Dossier current) {
        Dossier home =
                link.getDossierId().equals(current.getId())
                        ? current
                        : dossiers.findById(link.getDossierId()).orElseThrow();
        List<Dossier> all = links.dossiersOf(link, home);
        if (all.size() < 2) {
            return List.of();
        }
        return all.stream()
                .sorted(Comparator.comparing(Dossier::getId).reversed())
                .map(
                        x -> {
                            Progress p = progress(x);
                            return new OtherDossier(
                                    x.getId(),
                                    p.kind(),
                                    p.stage(),
                                    x.getCreatedAt(),
                                    x.getId().equals(current.getId()));
                        })
                .toList();
    }

    /** Ce que l'agence gère pour cette personne ; vide si le lien n'est pas celui d'un contact. */
    private List<ClientAccount> accountsOf(ClientAuthToken link) {
        if (!links.personConfirmed(link)) {
            return List.of();
        }
        List<Long> customers =
                customerContacts.findByContactIdOrderById(link.getContactId()).stream()
                        .map(CustomerContactEntity::getCustomerId)
                        .distinct()
                        .toList();
        if (customers.isEmpty()) {
            return List.of();
        }
        return accounts.findByCustomerIdInOrderByOpenedAtDesc(customers).stream()
                .filter(a -> link.getOrgId().equals(a.getOrgId()))
                .map(
                        a ->
                                new ClientAccount(
                                        a.getId(),
                                        a.getKind().name(),
                                        a.getStatus().name(),
                                        a.getOpenedAt(),
                                        a.getClosedAt()))
                .toList();
    }

    private static boolean rating(Integer value, boolean required) {
        return value == null ? !required : value >= 1 && value <= 5;
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value == null ? "" : value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw bad("Valeur inconnue : " + value);
        }
    }

    private static String clientName(Dossier d) {
        return d.getLeadName() != null && !d.getLeadName().isBlank()
                ? d.getLeadName()
                : "votre client";
    }

    private static String clip(String s, int max) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.strip();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static String excerpt(String s, int max) {
        String c = s.strip().replaceAll("\\s+", " ");
        return c.length() > max ? c.substring(0, max - 1) + "…" : c;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
