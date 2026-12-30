package com.example.backend.service;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.repository.AnnonceDossierMatchRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.visits.VisitBookingEntity;
import com.example.backend.visits.VisitBookingRepository;
import com.example.backend.whatsapptemplates.TemplateField;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Remplit les parties variables d'un modèle WhatsApp avec ce que contient le dossier. Une donnée
 * absente bloque l'envoi avec sa raison : Atlas n'invente jamais une date, un prix ou un lieu.
 */
@Component
public class TemplateFieldResolver {

    private static final Locale ARABIC = Locale.forLanguageTag("ar-MA");

    private final AnnonceRepository annonces;
    private final AnnonceDossierMatchRepository matches;
    private final AppointmentRepository appointments;
    private final VisitBookingRepository bookings;
    private final OrganizationRepository organizations;
    private final String publicBaseUrl;

    public TemplateFieldResolver(
            AnnonceRepository annonces,
            AnnonceDossierMatchRepository matches,
            AppointmentRepository appointments,
            VisitBookingRepository bookings,
            OrganizationRepository organizations,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl) {
        this.annonces = annonces;
        this.matches = matches;
        this.appointments = appointments;
        this.bookings = bookings;
        this.organizations = organizations;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** Dernière visite faite dont on connaît le bien. */
    record LastVisit(Long appointmentId, LocalDateTime start, String title) {}

    /**
     * @param values une valeur par partie, dans l'ordre ; vide si {@code missing} est rempli
     * @param missing première donnée absente, en clair ; null si tout y est
     * @param match suivi du bien choisi pour ce client (null sans bien)
     * @param subject bien dont parle le message, pour l'historique
     * @param lastVisitId rendez-vous dont on demande l'avis
     */
    public record Resolved(
            List<String> values,
            String missing,
            AnnonceDossierMatch match,
            String subject,
            Long lastVisitId) {}

    /**
     * @param annonceId bien choisi pour ce client ; sans lui, c'est l'annonce du dossier
     * @param aboutLastVisit le message demande un avis : une visite faite est exigée, même si le
     *     texte de l'agence n'en cite plus rien
     */
    public Resolved resolve(
            Dossier d,
            List<TemplateField> fields,
            String language,
            Long annonceId,
            boolean aboutLastVisit) {
        Context c = new Context(d, "ar".equals(language), annonceId);
        List<String> values = new ArrayList<>();
        String missing =
                aboutLastVisit ? c.value(TemplateField.LAST_VISIT_PROPERTY).missing() : null;
        for (TemplateField f : missing == null ? fields : List.<TemplateField>of()) {
            Found v = c.value(f);
            if (v.value() == null) {
                missing = v.missing();
                break;
            }
            values.add(v.value());
        }
        return new Resolved(
                missing == null ? values : List.of(),
                missing,
                c.match,
                c.subject,
                c.lastVisit == null || c.lastVisit.isEmpty()
                        ? null
                        : c.lastVisit.get().appointmentId());
    }

    private record Found(String value, String missing) {
        static Found of(String value, String missing) {
            return value == null || value.isBlank()
                    ? new Found(null, missing)
                    : new Found(value, null);
        }
    }

    private final class Context {

        private final Dossier d;
        private final boolean ar;
        private final Long annonceId;
        private final AnnonceDossierMatch match;
        private final Annonce annonce;
        private Optional<LastVisit> lastVisit;
        private Optional<AppointmentEntity> next;
        private String subject;

        Context(Dossier d, boolean ar, Long annonceId) {
            this.d = d;
            this.ar = ar;
            this.annonceId = annonceId;
            this.match =
                    annonceId == null
                            ? null
                            : matches.findByOrgIdAndDossierIdAndAnnonceId(
                                            d.getOrgId(), d.getId(), annonceId)
                                    .orElse(null);
            Long id = match != null ? match.getAnnonceId() : d.getAnnonceId();
            this.annonce = id == null ? null : annonce(id);
        }

        Found value(TemplateField f) {
            return switch (f) {
                case CLIENT_FIRST_NAME -> {
                    String first = PropertyPitchService.firstName(d.getLeadName());
                    yield Found.of(
                            first != null ? first : ar ? "سيدتي، سيدي" : "Madame, Monsieur", null);
                }
                case CLIENT_NAME ->
                        Found.of(d.getLeadName(), "Le nom du client n'est pas renseigné.");
                case PROJECT -> {
                    subject = title(annonce);
                    yield Found.of(
                            subject != null
                                    ? subject
                                    : ar ? "مشروعكم العقاري" : "votre projet immobilier",
                            null);
                }
                case PROPERTY_TITLE, PROPERTY_CITY, PROPERTY_PRICE, PROPERTY_LINK -> property(f);
                case VISIT_DATE ->
                        appointment(a -> a.getStartTime().format(day()), "Aucun rendez-vous prévu.");
                case VISIT_TIME ->
                        appointment(
                                a ->
                                        a.getStartTime()
                                                .format(DateTimeFormatter.ofPattern("HH:mm")),
                                "Aucun rendez-vous prévu.");
                case VISIT_PLACE ->
                        appointment(
                                a ->
                                        a.isRemote() && a.getMeetingUrl() != null
                                                ? a.getMeetingUrl()
                                                : a.getLocation(),
                                "Le lieu du prochain rendez-vous n'est pas renseigné.");
                case LAST_VISIT_PROPERTY -> lastVisit(LastVisit::title);
                case LAST_VISIT_DATE -> lastVisit(v -> v.start().format(day()));
                case AGENT_NAME ->
                        Found.of(
                                d.getAssignedToName() != null && !d.getAssignedToName().isBlank()
                                        ? d.getAssignedToName()
                                        : ar ? "مستشاركم" : "votre conseiller",
                                null);
                case AGENCY_NAME ->
                        Found.of(
                                organization()
                                        .map(OrganizationEntity::getDisplayName)
                                        .filter(n -> !n.isBlank())
                                        .orElse(ar ? "الوكالة" : "l'agence"),
                                null);
                case AGENCY_PHONE ->
                        Found.of(
                                organization()
                                        .map(OrganizationEntity::getContactPhone)
                                        .orElse(null),
                                "Le téléphone de l'agence n'est pas renseigné (Paramètres,"
                                        + " Informations).");
                default -> new Found(null, "Ce modèle ne part que tout seul.");
            };
        }

        private Found property(TemplateField f) {
            if (match != null && AnnonceDossierMatch.STATUS_DISMISSED.equals(match.getStatus())) {
                return new Found(null, PropertyPitchService.BLOCKER_DISMISSED);
            }
            if (annonce == null || (annonceId != null && match == null)) {
                return new Found(null, "Choisissez d'abord un bien pour ce client.");
            }
            // Le message parle d'un bien à voir : son annonce doit s'ouvrir.
            if (AnnonceStatus.normalize(annonce.getStatus()) != AnnonceStatus.PUBLISHED
                    || annonce.getPlatformHeldAt() != null) {
                return new Found(
                        null, "Ce bien n'est pas publié : le client ne pourrait pas le voir.");
            }
            subject = title(annonce);
            String incomplete = "Il manque le titre, le prix ou la ville de ce bien.";
            return switch (f) {
                case PROPERTY_TITLE -> Found.of(title(annonce), incomplete);
                case PROPERTY_CITY -> Found.of(annonce.getCity(), incomplete);
                case PROPERTY_PRICE ->
                        Found.of(annonce.getPrice() == null ? null : price(annonce), incomplete);
                default ->
                        Found.of(publicBaseUrl + "/annonces/" + annonce.getId(), incomplete);
            };
        }

        private Found appointment(
                java.util.function.Function<AppointmentEntity, String> read, String missing) {
            if (next == null) {
                LocalDateTime now = LocalDateTime.now();
                next =
                        appointments.findByDossier_Id(d.getId()).stream()
                                .filter(a -> AppointmentStatus.PLANNED.contains(a.getStatus()))
                                .filter(a -> a.getStartTime() != null)
                                .filter(a -> a.getStartTime().isAfter(now))
                                .min(Comparator.comparing(AppointmentEntity::getStartTime));
            }
            return next.isEmpty()
                    ? new Found(null, "Aucun rendez-vous prévu.")
                    : Found.of(read.apply(next.get()), missing);
        }

        private Found lastVisit(java.util.function.Function<LastVisit, String> read) {
            if (lastVisit == null) {
                lastVisit = findLastVisit();
            }
            if (lastVisit.isEmpty()) {
                return new Found(null, "Aucune visite passée d'un bien dans ce dossier.");
            }
            subject = lastVisit.get().title();
            return Found.of(read.apply(lastVisit.get()), null);
        }

        /** Le bien est connu si la visite vient du portail ou d'une proposition de bien. */
        private Optional<LastVisit> findLastVisit() {
            LocalDateTime now = LocalDateTime.now();
            List<AnnonceDossierMatch> links =
                    matches.findByOrgIdAndDossierIdOrderByScoreDescIdAsc(d.getOrgId(), d.getId());
            return appointments.findByDossier_Id(d.getId()).stream()
                    .filter(a -> a.getEndTime() != null && a.getEndTime().isBefore(now))
                    .filter(
                            a ->
                                    !AppointmentStatus.NOT_HELD.contains(a.getStatus())
                                            && a.getStatus() != AppointmentStatus.RESCHEDULED)
                    .sorted(Comparator.comparing(AppointmentEntity::getStartTime).reversed())
                    .map(
                            a -> {
                                Long id =
                                        bookings.findByAppointmentId(a.getId())
                                                .map(VisitBookingEntity::getAnnonceId)
                                                .orElseGet(() -> visited(links, a.getId()));
                                String title = id == null ? null : title(annonce(id));
                                return title == null
                                        ? null
                                        : new LastVisit(a.getId(), a.getStartTime(), title);
                            })
                    .filter(java.util.Objects::nonNull)
                    .findFirst();
        }

        private Long visited(List<AnnonceDossierMatch> links, Long appointmentId) {
            return links.stream()
                    .filter(m -> appointmentId.equals(m.getVisitAppointmentId()))
                    .map(AnnonceDossierMatch::getAnnonceId)
                    .findFirst()
                    .orElse(null);
        }

        private Annonce annonce(Long id) {
            return annonces.findById(id)
                    .filter(a -> d.getOrgId().equals(a.getOrgId()))
                    .orElse(null);
        }

        private Optional<OrganizationEntity> organization() {
            return organizations.findByOrgId(d.getOrgId());
        }

        private DateTimeFormatter day() {
            return DateTimeFormatter.ofPattern("EEEE d MMMM", ar ? ARABIC : Locale.FRENCH);
        }

        private String price(Annonce a) {
            String amount =
                    String.format(Locale.FRANCE, "%,.0f", a.getPrice()).replaceAll("\\h", " ");
            String currency = a.getCurrency() == null ? "MAD" : a.getCurrency();
            boolean monthly =
                    a.getType() == AnnonceType.RENT
                            || a.getType() == AnnonceType.RENTAL
                            || a.getType() == AnnonceType.LEASE;
            if (ar) {
                return amount
                        + " "
                        + ("MAD".equals(currency) ? "درهم" : currency)
                        + (monthly ? " شهريا" : "");
            }
            return amount + " " + currency + (monthly ? " par mois" : "");
        }
    }

    private static String title(Annonce a) {
        return a == null || a.getTitle() == null || a.getTitle().isBlank() ? null : a.getTitle();
    }
}
