package com.example.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.ScheduledReportEntity;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.ReportFormat;
import com.example.backend.entity.enums.ReportFrequency;
import com.example.backend.platform.SuspendedOrganizations;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.ScheduledReportRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/** Rapports envoyés par e-mail : une fois, à l'heure, aux bons membres, avec les bons chiffres. */
@BackendE2ETest
@TestPropertySource(properties = "atlas.reports.cron=-")
class ScheduledReportBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "rapports-a";
    private static final String B = "rapports-b";
    private static final String PATH = "/api/v1/scheduled-reports";

    @Autowired private ScheduledReportService service;
    @Autowired private ScheduledReportRepository reports;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private DossierRepository dossiers;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager em;
    @MockitoBean private JavaMailSender mailSender;
    @MockitoBean private TeamDirectoryService team;
    @MockitoBean private SuspendedOrganizations suspended;

    private final LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);

    @BeforeEach
    void setUp() {
        when(mailSender.createMimeMessage())
                .thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
        when(suspended.orgIds()).thenReturn(Set.of());
        directory(true, manager("u-mgr", true), member("u-agent", "AGENT", true));
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private static TeamMemberResponse member(String id, String role, boolean enabled) {
        return new TeamMemberResponse(id, id, id + "@agence.ma", role, enabled);
    }

    private static TeamMemberResponse manager(String id, boolean enabled) {
        return member(id, "MANAGER", enabled);
    }

    private void directory(boolean authoritative, TeamMemberResponse... members) {
        when(team.team(anyString()))
                .thenReturn(new TeamDirectoryService.Team(List.of(members), authoritative));
    }

    private ScheduledReportEntity due(String org, LocalDateTime at) {
        ScheduledReportEntity r = new ScheduledReportEntity();
        r.setOrgId(org);
        r.setName("Point direction");
        r.setReportType(ScheduledReportService.REPORT_TYPE);
        r.setFrequency(ReportFrequency.WEEKLY);
        r.setFormat(ReportFormat.CSV);
        r.setRecipients(List.of("u-mgr"));
        r.setDayOfWeek(DayOfWeek.MONDAY);
        r.setHour(8);
        r.setEnabled(true);
        r.setNextRunAt(at);
        return reports.saveAndFlush(r);
    }

    private ScheduledReportEntity reload(ScheduledReportEntity r) {
        em.flush();
        em.clear();
        return reports.findById(r.getId()).orElseThrow();
    }

    /** Dossiers arrivés le mercredi de la semaine précédente. */
    private void lastWeek(String org, DossierStatus status, String source, int count) {
        TenantContext.setOrgId(org);
        LocalDateTime wednesday =
                now.toLocalDate()
                        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                        .minusDays(5)
                        .atTime(12, 0);
        for (int i = 0; i < count; i++) {
            Dossier d =
                    data.dossierBuilder()
                            .withOrgId(org)
                            .withLeadName("Client Secret")
                            .withStatus(status)
                            .persist();
            d.setLeadSource(source);
            dossiers.saveAndFlush(d);
            jdbc.update(
                    "UPDATE dossier SET created_at = ? WHERE id = ?",
                    Timestamp.valueOf(wednesday),
                    d.getId());
        }
        em.clear();
        TenantContext.clear();
    }

    private MimeMessage sent() {
        ArgumentCaptor<MimeMessage> mail = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, times(1)).send(mail.capture());
        return mail.getValue();
    }

    private static String csv(MimeMessage mail) throws Exception {
        mail.saveChanges();
        Multipart parts = (Multipart) mail.getContent();
        for (int i = 0; i < parts.getCount(); i++) {
            BodyPart p = parts.getBodyPart(i);
            if (p.getFileName() != null) {
                return new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        throw new AssertionError("Aucun fichier joint");
    }

    // ------------------------------------------------------------------- dates

    private static LocalDateTime next(ReportFrequency f, DayOfWeek dow, Integer dom, String after) {
        return ScheduledReportService.nextRun(f, dow, dom, 8, LocalDateTime.parse(after));
    }

    @Test
    void theNextRunIsStrictlyLaterAndKeepsTheChosenDay() {
        // 21/12/2026 : un lundi.
        assertThat(next(ReportFrequency.WEEKLY, DayOfWeek.MONDAY, null, "2026-12-21T07:59"))
                .isEqualTo("2026-12-21T08:00");
        assertThat(next(ReportFrequency.WEEKLY, DayOfWeek.MONDAY, null, "2026-12-21T08:00"))
                .isEqualTo("2026-12-28T08:00");
        assertThat(next(ReportFrequency.MONTHLY, null, 31, "2027-01-31T08:00"))
                .isEqualTo("2027-02-28T08:00");
        assertThat(next(ReportFrequency.MONTHLY, null, 31, "2027-02-28T08:00"))
                .isEqualTo("2027-03-31T08:00");
        assertThat(next(ReportFrequency.MONTHLY, null, 1, "2026-12-25T10:00"))
                .isEqualTo("2027-01-01T08:00");
    }

    @Test
    void theReportCoversTheLastCompletePeriod() {
        var week =
                ScheduledReportContent.Period.before(
                        ReportFrequency.WEEKLY, java.time.LocalDate.parse("2026-12-27"));
        assertThat(week.fileName()).isEqualTo("rapport-2026-12-14-au-2026-12-20.csv");
        var month =
                ScheduledReportContent.Period.before(
                        ReportFrequency.MONTHLY, java.time.LocalDate.parse("2027-01-01"));
        assertThat(month.label()).isEqualTo("du 01/12/2026 au 31/12/2026");
    }

    // ----------------------------------------------------------------- contenu

    @Test
    void theFileHoldsTheFiguresOfThisAgencyOnly() throws Exception {
        lastWeek(A, DossierStatus.NEW, "PORTAIL", 4);
        lastWeek(A, DossierStatus.WON, "=2+2;x", 1);
        lastWeek(B, DossierStatus.NEW, "Agence voisine", 3);
        ScheduledReportEntity r = due(A, now.minusMinutes(3));

        service.executeDueReports(now);

        MimeMessage mail = sent();
        assertThat(mail.getAllRecipients())
                .extracting(Object::toString)
                .containsExactly("u-mgr@agence.ma");
        assertThat(mail.getSubject()).startsWith("Point direction — rapport du ");
        String csv = csv(mail).replace('\u00a0', ' ');
        assertThat(csv)
                .startsWith("\uFEFFRapport;du ")
                .contains("Dossiers reçus;5\r\n", "Dossiers gagnés;1\r\n", "Taux de gain;20 %")
                .contains("Première réponse;—", "Nouveau;4;80 %", "Sans agent;5;1;20 %;—")
                .contains("Portail Atlas;4;80 %;—", "\"'=2+2;x\";1;20 %;—")
                .doesNotContain("Agence voisine", "Client Secret");
        ScheduledReportEntity after = reload(r);
        assertThat(after.getLastStatus()).isEqualTo("SUCCESS");
        assertThat(after.getRunCount()).isEqualTo(1);
        assertThat(after.getNextRunAt()).isAfter(now);
        assertThat(TenantContext.getOrgId()).isNull();
    }

    // ------------------------------------------------------------------- envoi

    @Test
    void twoRunsSendTheReportOnce() {
        ScheduledReportEntity r = due(A, now.minusMinutes(3));
        service.executeDueReports(now);
        service.executeDueReports(now);
        verify(mailSender, times(1)).send(any(MimeMessage.class));
        // Un second serveur, avec l'échéance déjà lue, ne la prend plus.
        assertThat(reports.claim(r.getId(), now.minusMinutes(3), now.plusDays(7))).isZero();
    }

    @Test
    void aReportMoreThanOneDayLateIsRescheduledNotSent() {
        ScheduledReportEntity r = due(A, now.minusHours(25));
        service.executeDueReports(now);
        verify(mailSender, never()).send(any(MimeMessage.class));
        ScheduledReportEntity after = reload(r);
        assertThat(after.getNextRunAt()).isAfter(now);
        assertThat(after.getLastStatus()).isEqualTo("FAILED");
        assertThat(after.getLastError()).contains("24 heures");
    }

    @Test
    void aMemberWhoLeftOrBecameAnAgentReceivesNothing() {
        ScheduledReportEntity r = due(A, now.minusMinutes(3));
        r.setRecipients(List.of("u-mgr", "u-parti", "u-coupe", "u-agent"));
        reports.saveAndFlush(r);
        directory(
                true,
                member("u-mgr", "AGENT", true),
                manager("u-coupe", false),
                member("u-agent", "AGENT", true));
        service.executeDueReports(now);
        verify(mailSender, never()).send(any(MimeMessage.class));
        assertThat(reload(r).getLastError()).startsWith("Aucun destinataire");
    }

    @Test
    void aSilentDirectoryPostponesAndASuspendedAgencyGetsNothing() {
        ScheduledReportEntity r = due(A, now.minusMinutes(3));
        directory(false);
        service.executeDueReports(now);
        assertThat(reload(r).getNextRunAt()).isEqualTo(now.minusMinutes(3));

        directory(true, manager("u-mgr", true));
        when(suspended.orgIds()).thenReturn(Set.of(A));
        service.executeDueReports(now);
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void aFailedSendIsNotedAndTheOthersStillLeave() {
        ScheduledReportEntity first = due(A, now.minusMinutes(4));
        ScheduledReportEntity second = due(B, now.minusMinutes(3));
        doThrow(new MailSendException("smtp secret.interne:25"))
                .doNothing()
                .when(mailSender)
                .send(any(MimeMessage.class));
        service.executeDueReports(now);

        List<ScheduledReportEntity> both = List.of(reload(first), reload(second));
        assertThat(both)
                .extracting(ScheduledReportEntity::getLastStatus)
                .containsExactlyInAnyOrder("FAILED", "SUCCESS");
        assertThat(both)
                .filteredOn(r -> "FAILED".equals(r.getLastStatus()))
                .allSatisfy(
                        r -> {
                            assertThat(r.getLastError())
                                    .contains("n’est pas parti")
                                    .doesNotContain("secret");
                            assertThat(r.getNextRunAt()).isAfter(now);
                        });
    }

    // ------------------------------------------------------------------- routes

    private static Map<String, Object> body(Object... changes) {
        Map<String, Object> b = new HashMap<>();
        b.put("name", "Point direction");
        b.put("frequency", "MONTHLY");
        b.put("dayOfMonth", 31);
        b.put("hour", 9);
        b.put("recipients", List.of("u-mgr"));
        for (int i = 0; i < changes.length; i += 2) {
            b.put((String) changes[i], changes[i + 1]);
        }
        return b;
    }

    private ResultActions create(Map<String, Object> body) throws Exception {
        return mockMvc.perform(
                post(PATH)
                        .header("X-Org-Id", A)
                        .with(asUser(A, "u-mgr", "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    @Test
    void onlyWhatCanBeSentIsAccepted() throws Exception {
        create(body())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.format").value("CSV"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(
                        jsonPath("$.nextRunAt")
                                .value(org.hamcrest.Matchers.containsString("T09:00")));
        create(body("frequency", "DAILY")).andExpect(status().isBadRequest());
        create(body("format", "PDF")).andExpect(status().isBadRequest());
        create(body("reportType", "PIPELINE")).andExpect(status().isBadRequest());
        create(body("hour", 24)).andExpect(status().isBadRequest());
        create(body("dayOfMonth", 0)).andExpect(status().isBadRequest());
        create(body("recipients", List.of())).andExpect(status().isBadRequest());
        create(body("recipients", List.of("u-agent"))).andExpect(status().isBadRequest());
        create(body("recipients", List.of("dehors@ailleurs.ma")))
                .andExpect(status().isBadRequest());
        directory(false);
        create(body()).andExpect(status().isServiceUnavailable());
    }

    @Test
    void sendingNowDoesNotMoveTheNextRun() throws Exception {
        LocalDateTime planned = now.plusDays(3);
        ScheduledReportEntity r = due(A, planned);
        em.clear();
        mockMvc.perform(
                        post(PATH + "/" + r.getId() + "/run")
                                .header("X-Org-Id", A)
                                .with(asUser(A, "u-mgr", "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastStatus").value("SUCCESS"))
                .andExpect(jsonPath("$.runCount").value(1));
        sent();
        assertThat(reload(r).getNextRunAt()).isEqualTo(planned);
        mockMvc.perform(
                        get(PATH).header("X-Org-Id", B).with(asUser(B, "u-b", "ADMIN")))
                .andExpect(jsonPath("$.content.length()").value(0));
    }
}
