package com.example.backend.service;

import com.example.backend.branding.AgencyEmailLayout;
import com.example.backend.dto.ScheduledReportRequest;
import com.example.backend.dto.ScheduledReportResponse;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entity.ScheduledReportEntity;
import com.example.backend.entity.enums.ReportFormat;
import com.example.backend.entity.enums.ReportFrequency;
import com.example.backend.platform.SuspendedOrganizations;
import com.example.backend.repository.ScheduledReportRepository;
import com.example.backend.service.ScheduledReportContent.Period;
import com.example.backend.util.TenantContext;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.hibernate.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Rapports envoyés par e-mail aux managers et administrateurs de l'agence, chaque semaine ou chaque
 * mois, à l'heure du Maroc. Les destinataires sont des membres : un membre parti ou devenu agent ne
 * reçoit plus rien, même s'il figure encore dans la liste.
 */
@Service
public class ScheduledReportService {

    private static final Logger logger = LoggerFactory.getLogger(ScheduledReportService.class);

    static final String REPORT_TYPE = "AGENCY_SUMMARY";
    static final ZoneId MOROCCO = ZoneId.of("Africa/Casablanca");

    private static final int MAX_LATE_HOURS = 24;
    private static final Set<String> READERS = Set.of("ADMIN", "MANAGER");

    /** Échec dont le texte français est montré à l'agence. */
    private static class SendFailure extends RuntimeException {
        SendFailure(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private final ScheduledReportRepository reports;
    private final ReportingService reporting;
    private final TeamDirectoryService team;
    private final SuspendedOrganizations suspended;
    private final AgencyEmailLayout layout;
    private final JavaMailSender mailSender;
    private final EntityManager entityManager;
    private final TransactionTemplate transaction;
    private final String sender;

    public ScheduledReportService(
            ScheduledReportRepository reports,
            ReportingService reporting,
            TeamDirectoryService team,
            SuspendedOrganizations suspended,
            AgencyEmailLayout layout,
            JavaMailSender mailSender,
            EntityManager entityManager,
            PlatformTransactionManager transactionManager,
            @Value("${atlas.reports.mail-from:}") String sender) {
        this.reports = reports;
        this.reporting = reporting;
        this.team = team;
        this.suspended = suspended;
        this.layout = layout;
        this.mailSender = mailSender;
        this.entityManager = entityManager;
        this.transaction = new TransactionTemplate(transactionManager);
        this.sender = sender;
    }

    // ---------------------------------------------------------------- réglages

    @Transactional
    public ScheduledReportResponse createScheduledReport(
            String orgId, ScheduledReportRequest request) {
        ScheduledReportEntity entity = new ScheduledReportEntity();
        entity.setOrgId(orgId);
        entity.setEnabled(true);
        apply(entity, request);
        return mapToResponse(reports.save(entity));
    }

    @Transactional(readOnly = true)
    public Page<ScheduledReportResponse> getScheduledReports(String orgId, Pageable pageable) {
        return reports.findByOrgId(orgId, pageable).map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public ScheduledReportResponse getScheduledReport(Long id, String orgId) {
        return mapToResponse(own(id, orgId));
    }

    @Transactional
    public ScheduledReportResponse updateScheduledReport(
            Long id, String orgId, ScheduledReportRequest request) {
        ScheduledReportEntity entity = own(id, orgId);
        apply(entity, request);
        return mapToResponse(reports.save(entity));
    }

    @Transactional
    public void deleteScheduledReport(Long id, String orgId) {
        reports.delete(own(id, orgId));
    }

    private ScheduledReportEntity own(Long id, String orgId) {
        return reports.findById(id)
                .filter(r -> r.getOrgId().equals(orgId))
                .orElseThrow(
                        () -> new EntityNotFoundException("Scheduled report not found: " + id));
    }

    private void apply(ScheduledReportEntity entity, ScheduledReportRequest request) {
        ReportFrequency frequency = request.getFrequency();
        if (frequency != ReportFrequency.WEEKLY && frequency != ReportFrequency.MONTHLY) {
            throw refused("Un rapport part chaque semaine ou chaque mois.");
        }
        if (request.getFormat() != null && request.getFormat() != ReportFormat.CSV) {
            throw refused("Le fichier joint est au format CSV.");
        }
        if (request.getReportType() != null && !REPORT_TYPE.equals(request.getReportType())) {
            throw refused("Ce type de rapport n’existe pas.");
        }
        List<String> recipients = request.getRecipients().stream().distinct().toList();
        TeamDirectoryService.Team members = team.team(entity.getOrgId());
        if (!members.authoritative()) {
            throw directoryUnavailable();
        }
        if (readers(members, recipients).size() != recipients.size()) {
            throw refused(
                    "Un destinataire n’est pas un manager ou un administrateur actif de l’agence,"
                            + " ou n’a pas d’adresse e-mail.");
        }

        entity.setName(request.getName().trim());
        entity.setDescription(request.getDescription());
        entity.setReportType(REPORT_TYPE);
        entity.setFrequency(frequency);
        entity.setFormat(ReportFormat.CSV);
        entity.setRecipients(recipients);
        entity.setDayOfWeek(
                request.getDayOfWeek() != null ? request.getDayOfWeek() : DayOfWeek.MONDAY);
        entity.setDayOfMonth(request.getDayOfMonth() != null ? request.getDayOfMonth() : 1);
        entity.setHour(request.getHour() != null ? request.getHour() : 8);
        if (request.getEnabled() != null) {
            entity.setEnabled(request.getEnabled());
        }
        entity.setNextRunAt(next(entity, LocalDateTime.now()));
    }

    /** Membres de la liste qui peuvent lire un rapport : actifs, manager ou admin, avec e-mail. */
    private static List<TeamMemberResponse> readers(
            TeamDirectoryService.Team members, List<String> ids) {
        return members.members().stream()
                .filter(m -> ids.contains(m.userId()) && m.enabled() && m.role() != null)
                .filter(m -> READERS.contains(m.role()))
                .filter(m -> m.email() != null && !m.email().isBlank())
                .toList();
    }

    private static ResponseStatusException refused(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    private static ResponseStatusException directoryUnavailable() {
        return new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "TEAM_UNAVAILABLE: La liste des membres de l’agence ne répond pas. Réessayez plus"
                        + " tard.");
    }

    // ------------------------------------------------------------------- envoi

    @Scheduled(cron = "${atlas.reports.cron:0 */5 * * * *}", zone = "Africa/Casablanca")
    public void executeDueReports() {
        executeDueReports(LocalDateTime.now());
    }

    /** Envoie les rapports arrivés à échéance ; l'échec de l'un n'arrête pas les autres. */
    void executeDueReports(LocalDateTime now) {
        List<ScheduledReportEntity> due = reports.findDueReports(now);
        if (due.isEmpty()) {
            return;
        }
        Set<String> hidden = suspended.orgIds();
        for (ScheduledReportEntity report : due) {
            if (hidden.contains(report.getOrgId())) {
                continue;
            }
            try {
                executeDue(report, now);
            } catch (RuntimeException e) {
                logger.error("Scheduled report {} failed", report.getId(), e);
            }
        }
    }

    private void executeDue(ScheduledReportEntity report, LocalDateTime now) {
        LocalDateTime due = report.getNextRunAt();
        boolean late = due.isBefore(now.minusHours(MAX_LATE_HOURS));
        TeamDirectoryService.Team members = late ? null : team.team(report.getOrgId());
        if (!late && !members.authoritative()) {
            // Annuaire muet : l'échéance reste due, nouvel essai dans 5 minutes.
            return;
        }
        // Prise de l'envoi avant de l'exécuter : un second serveur, ou un second passage, ne trouve
        // plus cette échéance.
        Integer claimed =
                transaction.execute(t -> reports.claim(report.getId(), due, next(report, now)));
        if (claimed == null || claimed == 0) {
            return;
        }
        if (late) {
            record(
                    report.getId(),
                    now,
                    "L’envoi prévu a été manqué de plus de 24 heures ; le prochain partira à sa"
                            + " date.");
            return;
        }
        send(report, members, toMorocco(due).toLocalDate(), now);
    }

    /** « Envoyer maintenant » : la prochaine échéance ne bouge pas. */
    public ScheduledReportResponse runNow(Long id, String orgId) {
        ScheduledReportEntity report = transaction.execute(t -> own(id, orgId));
        TeamDirectoryService.Team members = team.team(orgId);
        if (!members.authoritative()) {
            throw directoryUnavailable();
        }
        LocalDateTime now = LocalDateTime.now();
        send(report, members, toMorocco(now).toLocalDate(), now);
        return transaction.execute(t -> mapToResponse(own(id, orgId)));
    }

    private void send(
            ScheduledReportEntity report,
            TeamDirectoryService.Team members,
            LocalDate day,
            LocalDateTime now) {
        String error = null;
        try {
            List<String> ids = report.getRecipients() == null ? List.of() : report.getRecipients();
            List<TeamMemberResponse> to = readers(members, ids);
            if (to.isEmpty()) {
                throw new SendFailure(
                        "Aucun destinataire n’est encore manager ou administrateur de l’agence.",
                        null);
            }
            Period period = Period.before(report.getFrequency(), day);
            mail(report, to, period, read(report.getOrgId(), period));
        } catch (SendFailure e) {
            logger.warn("Scheduled report {}: {}", report.getId(), e.getMessage(), e.getCause());
            error = e.getMessage();
        } catch (RuntimeException e) {
            logger.error("Scheduled report {} could not be prepared", report.getId(), e);
            error = "Le rapport n’a pas pu être préparé.";
        }
        record(report.getId(), now, error);
    }

    /**
     * Chiffres de la seule agence. Une tâche de fond n'a pas de filtre d'agence, et les lectures de
     * {@link ReportingService} comptent dessus : il est activé ici, puis remis comme avant.
     */
    private ScheduledReportContent read(String orgId, Period period) {
        return transaction.execute(
                t -> {
                    Session session = entityManager.unwrap(Session.class);
                    boolean filtered = session.getEnabledFilter("orgIdFilter") != null;
                    String previous = TenantContext.getOrgId();
                    TenantContext.setOrgId(orgId);
                    session.enableFilter("orgIdFilter").setParameter("orgId", orgId);
                    try {
                        LocalDateTime from = fromMorocco(period.from().atStartOfDay());
                        LocalDateTime to = fromMorocco(period.to().atTime(23, 59, 59));
                        return new ScheduledReportContent(
                                period,
                                reporting.generateKpiReport(from, to, orgId),
                                reporting.generateAnalyticsData(from, to, orgId));
                    } finally {
                        if (!filtered) {
                            session.disableFilter("orgIdFilter");
                        }
                        if (previous == null) {
                            TenantContext.clear();
                        } else {
                            TenantContext.setOrgId(previous);
                            if (filtered) {
                                session.enableFilter("orgIdFilter").setParameter("orgId", previous);
                            }
                        }
                    }
                });
    }

    private void mail(
            ScheduledReportEntity report,
            List<TeamMemberResponse> to,
            Period period,
            ScheduledReportContent content) {
        try {
            Map<String, Object> body =
                    layout.payload(report.getOrgId(), content.text(report.getName()));
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            if (!sender.isBlank()) {
                helper.setFrom(sender);
            }
            helper.setTo(to.stream().map(TeamMemberResponse::email).toArray(String[]::new));
            helper.setSubject(
                    report.getName().replaceAll("\\s+", " ") + " — rapport " + period.label());
            helper.setText((String) body.get("textBody"), (String) body.get("htmlBody"));
            helper.addAttachment(
                    period.fileName(), new ByteArrayResource(content.csv()), "text/csv");
            mailSender.send(message);
        } catch (MessagingException | MailException e) {
            throw new SendFailure("L’e-mail n’est pas parti : le serveur d’envoi l’a refusé.", e);
        }
    }

    private void record(Long id, LocalDateTime at, String error) {
        transaction.executeWithoutResult(
                t ->
                        reports.findById(id)
                                .ifPresent(
                                        r -> {
                                            r.setLastRunAt(at);
                                            r.setLastStatus(error == null ? "SUCCESS" : "FAILED");
                                            r.setLastError(error);
                                            if (error == null) {
                                                long count =
                                                        r.getRunCount() == null
                                                                ? 0
                                                                : r.getRunCount();
                                                r.setRunCount(count + 1);
                                            }
                                            reports.save(r);
                                        }));
    }

    // ------------------------------------------------------------------- dates

    private static LocalDateTime next(ScheduledReportEntity r, LocalDateTime after) {
        return fromMorocco(
                nextRun(
                        r.getFrequency(),
                        r.getDayOfWeek(),
                        r.getDayOfMonth(),
                        r.getHour(),
                        toMorocco(after)));
    }

    /** Première échéance strictement après {@code after} ; tout est à l'heure du Maroc. */
    static LocalDateTime nextRun(
            ReportFrequency frequency,
            DayOfWeek dayOfWeek,
            Integer dayOfMonth,
            Integer hour,
            LocalDateTime after) {
        int h = hour != null ? hour : 8;
        if (frequency == ReportFrequency.MONTHLY) {
            int day = dayOfMonth != null ? dayOfMonth : 1;
            YearMonth month = YearMonth.from(after);
            LocalDateTime run = inMonth(month, day, h);
            // Repart du jour demandé : le 31 redevient le 31 après un mois plus court.
            return run.isAfter(after) ? run : inMonth(month.plusMonths(1), day, h);
        }
        DayOfWeek day = dayOfWeek != null ? dayOfWeek : DayOfWeek.MONDAY;
        LocalDateTime run =
                after.toLocalDate().with(TemporalAdjusters.nextOrSame(day)).atTime(h, 0);
        return run.isAfter(after) ? run : run.plusWeeks(1);
    }

    private static LocalDateTime inMonth(YearMonth month, int day, int hour) {
        return month.atDay(Math.min(day, month.lengthOfMonth())).atTime(hour, 0);
    }

    /** Les dates sont enregistrées à l'heure du serveur, comme partout dans Atlas. */
    private static LocalDateTime toMorocco(LocalDateTime server) {
        return server.atZone(ZoneId.systemDefault())
                .withZoneSameInstant(MOROCCO)
                .toLocalDateTime();
    }

    private static LocalDateTime fromMorocco(LocalDateTime morocco) {
        return morocco.atZone(MOROCCO)
                .withZoneSameInstant(ZoneId.systemDefault())
                .toLocalDateTime();
    }

    private ScheduledReportResponse mapToResponse(ScheduledReportEntity entity) {
        ScheduledReportResponse response = new ScheduledReportResponse();
        response.setId(entity.getId());
        response.setName(entity.getName());
        response.setDescription(entity.getDescription());
        response.setReportType(entity.getReportType());
        response.setFrequency(entity.getFrequency());
        response.setFormat(entity.getFormat());
        response.setRecipients(entity.getRecipients());
        response.setParameters(entity.getParameters());
        response.setDayOfWeek(entity.getDayOfWeek());
        response.setDayOfMonth(entity.getDayOfMonth());
        response.setHour(entity.getHour());
        response.setEnabled(entity.getEnabled());
        response.setLastRunAt(
                entity.getLastRunAt() == null ? null : toMorocco(entity.getLastRunAt()));
        response.setNextRunAt(
                entity.getNextRunAt() == null ? null : toMorocco(entity.getNextRunAt()));
        response.setLastStatus(entity.getLastStatus());
        response.setLastError(entity.getLastError());
        response.setRunCount(entity.getRunCount());
        response.setCreatedAt(entity.getCreatedAt());
        response.setUpdatedAt(entity.getUpdatedAt());
        return response;
    }
}
