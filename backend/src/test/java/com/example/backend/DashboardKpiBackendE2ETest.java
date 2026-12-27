package com.example.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;

/**
 * Indicateurs du tableau de bord Pro. Chaque chiffre dit ce qu'il compte :
 *
 * <ul>
 *   <li>{@code annoncesPubliees} : annonces publiées aujourd'hui (stock, sans période) ;
 *   <li>{@code dossiersATraiter} : dossiers au statut Nouveau, pas encore pris en charge (stock) ;
 *   <li>{@code nouveauxDossiers} : dossiers arrivés sur la période, comparés à la période
 *       précédente de même longueur ; pas de pourcentage quand la période précédente est vide.
 * </ul>
 */
@BackendE2ETest
@WithMockUser(roles = {"PRO", "ADMIN"})
public class DashboardKpiBackendE2ETest extends BaseBackendE2ETest {

    @Override
    protected String[] e2eJwtRoles() {
        return new String[] {"PRO", "ADMIN"};
    }

    private static final String ORG_ID_1 = "test-org-dashboard-1";
    private static final String ORG_ID_2 = "test-org-dashboard-2";
    private static final String BASE_URL = "/api/v1/dashboard/kpis/trends";
    private static final String RECENT_URL = "/api/v1/dashboard/dossiers/recent";

    @Autowired private AnnonceRepository annonceRepository;

    @Autowired private DossierRepository dossierRepository;

    @BeforeEach
    void setUp() {
        annonceRepository.deleteAll();
        dossierRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        com.example.backend.util.TenantContext.clear();
    }

    private Annonce annonce(String orgId, AnnonceStatus status, LocalDateTime createdAt) {
        Annonce a = new Annonce();
        a.setOrgId(orgId);
        a.setTitle("Bien " + status);
        a.setStatus(status);
        a.setType(AnnonceType.SALE);
        a.setPrice(BigDecimal.valueOf(100000));
        a.setCurrency("MAD");
        a.setCreatedAt(createdAt);
        a.setUpdatedAt(createdAt);
        return annonceRepository.save(a);
    }

    private Dossier dossier(String orgId, DossierStatus status, LocalDateTime createdAt) {
        Dossier d = new Dossier();
        d.setOrgId(orgId);
        d.setLeadName("Lead " + status + " " + createdAt);
        d.setLeadPhone("+212600000000");
        d.setStatus(status);
        d.setCreatedAt(createdAt);
        d.setUpdatedAt(createdAt);
        return dossierRepository.save(d);
    }

    @Test
    void emptyAgency_allZero_andNoPercentage() throws Exception {
        mockMvc.perform(withTenantHeaders(get(BASE_URL), ORG_ID_1).param("period", "TODAY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annoncesPubliees.currentValue").value(0))
                .andExpect(jsonPath("$.dossiersATraiter.currentValue").value(0))
                .andExpect(jsonPath("$.nouveauxDossiers.currentValue").value(0))
                .andExpect(jsonPath("$.nouveauxDossiers.previousValue").value(0))
                .andExpect(jsonPath("$.nouveauxDossiers.percentageChange").doesNotExist())
                .andExpect(jsonPath("$.annoncesActives").doesNotExist());
    }

    @Test
    void annoncesPubliees_isTheStockOfPublishedListings_whateverThePeriod() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        annonce(ORG_ID_1, AnnonceStatus.PUBLISHED, now.minusYears(2));
        annonce(ORG_ID_1, AnnonceStatus.PUBLISHED, now.minusMinutes(1));
        annonce(ORG_ID_1, AnnonceStatus.DRAFT, now.minusMinutes(1));
        annonce(ORG_ID_1, AnnonceStatus.ARCHIVED, now.minusDays(3));

        for (String period : new String[] {"TODAY", "LAST_7_DAYS", "LAST_30_DAYS"}) {
            mockMvc.perform(withTenantHeaders(get(BASE_URL), ORG_ID_1).param("period", period))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.annoncesPubliees.currentValue").value(2));
        }
    }

    @Test
    void dossiersATraiter_isTheStockOfNewDossiers_only() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusDays(40));
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusMinutes(5));
        dossier(ORG_ID_1, DossierStatus.QUALIFIED, now.minusMinutes(5));
        dossier(ORG_ID_1, DossierStatus.APPOINTMENT, now.minusDays(2));
        dossier(ORG_ID_1, DossierStatus.WON, now.minusDays(2));

        mockMvc.perform(withTenantHeaders(get(BASE_URL), ORG_ID_1).param("period", "TODAY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dossiersATraiter.currentValue").value(2));
    }

    @Test
    void nouveauxDossiers_last7Days_comparedWithThePrevious7Days() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusDays(1));
        dossier(ORG_ID_1, DossierStatus.WON, now.minusDays(3));
        dossier(ORG_ID_1, DossierStatus.LOST, now.minusDays(6));
        dossier(ORG_ID_1, DossierStatus.QUALIFIED, now.minusDays(8));
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusDays(13));
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusDays(20));

        mockMvc.perform(withTenantHeaders(get(BASE_URL), ORG_ID_1).param("period", "LAST_7_DAYS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nouveauxDossiers.currentValue").value(3))
                .andExpect(jsonPath("$.nouveauxDossiers.previousValue").value(2))
                .andExpect(jsonPath("$.nouveauxDossiers.percentageChange").value(50.0));
    }

    @Test
    void eachCard_hasASevenPointCurve_oldestFirst() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusHours(12));
        dossier(ORG_ID_1, DossierStatus.WON, now.minusHours(60));
        dossier(ORG_ID_1, DossierStatus.LOST, now.minusHours(132));
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusDays(20));
        annonce(ORG_ID_1, AnnonceStatus.PUBLISHED, now.minusHours(36));
        annonce(ORG_ID_1, AnnonceStatus.DRAFT, now.minusHours(36));

        mockMvc.perform(withTenantHeaders(get(BASE_URL), ORG_ID_1).param("period", "LAST_7_DAYS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nouveauxDossiers.series.length()").value(7))
                .andExpect(jsonPath("$.nouveauxDossiers.series[1]").value(1))
                .andExpect(jsonPath("$.nouveauxDossiers.series[4]").value(1))
                .andExpect(jsonPath("$.nouveauxDossiers.series[6]").value(1))
                .andExpect(jsonPath("$.dossiersATraiter.series[6]").value(1))
                .andExpect(jsonPath("$.dossiersATraiter.series[4]").value(0))
                .andExpect(jsonPath("$.annoncesPubliees.series[5]").value(1));
        // Aujourd'hui seul : la courbe couvre quand même sept jours.
        mockMvc.perform(withTenantHeaders(get(BASE_URL), ORG_ID_1).param("period", "TODAY"))
                .andExpect(jsonPath("$.nouveauxDossiers.series.length()").value(7))
                .andExpect(jsonPath("$.nouveauxDossiers.series[1]").value(1));
    }

    @Test
    void nouveauxDossiers_today_comparedWithYesterdayAtTheSameHour() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusSeconds(1));
        // Hier, plus tôt que l'heure actuelle : compté dans la période précédente.
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusDays(1).minusSeconds(1));
        // Hier, plus tard que l'heure actuelle : hors comparaison (la journée n'est pas finie).
        if (now.plusHours(1).toLocalDate().equals(now.toLocalDate())) {
            dossier(ORG_ID_1, DossierStatus.NEW, now.minusDays(1).plusMinutes(30));
        }

        mockMvc.perform(withTenantHeaders(get(BASE_URL), ORG_ID_1).param("period", "TODAY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nouveauxDossiers.currentValue").value(1))
                .andExpect(jsonPath("$.nouveauxDossiers.previousValue").value(1))
                .andExpect(jsonPath("$.nouveauxDossiers.percentageChange").value(0.0));
    }

    @Test
    void nouveauxDossiers_nothingBefore_noPercentageRatherThanPlus100() throws Exception {
        dossier(ORG_ID_1, DossierStatus.NEW, LocalDateTime.now().minusDays(2));

        mockMvc.perform(withTenantHeaders(get(BASE_URL), ORG_ID_1).param("period", "LAST_30_DAYS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nouveauxDossiers.currentValue").value(1))
                .andExpect(jsonPath("$.nouveauxDossiers.previousValue").value(0))
                .andExpect(jsonPath("$.nouveauxDossiers.percentageChange").doesNotExist());
    }

    @Test
    void figuresStayWithinTheAgency() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        annonce(ORG_ID_1, AnnonceStatus.PUBLISHED, now.minusDays(1));
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusDays(1));
        annonce(ORG_ID_2, AnnonceStatus.PUBLISHED, now.minusDays(1));
        annonce(ORG_ID_2, AnnonceStatus.PUBLISHED, now.minusDays(1));
        dossier(ORG_ID_2, DossierStatus.NEW, now.minusDays(1));
        dossier(ORG_ID_2, DossierStatus.NEW, now.minusDays(1));

        mockMvc.perform(withTenantHeaders(get(BASE_URL), ORG_ID_1).param("period", "LAST_7_DAYS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annoncesPubliees.currentValue").value(1))
                .andExpect(jsonPath("$.dossiersATraiter.currentValue").value(1))
                .andExpect(jsonPath("$.nouveauxDossiers.currentValue").value(1));
    }

    @Test
    void missingOrgIdHeader_returns400() throws Exception {
        mockMvc.perform(get(BASE_URL).param("period", "TODAY"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("Missing required header: X-Org-Id"));
    }

    @Test
    void noOrUnknownPeriod_defaultsToLast30Days() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusDays(20));
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusDays(45));

        mockMvc.perform(withTenantHeaders(get(BASE_URL), ORG_ID_1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nouveauxDossiers.currentValue").value(1))
                .andExpect(jsonPath("$.nouveauxDossiers.previousValue").value(1));
        mockMvc.perform(withTenantHeaders(get(BASE_URL), ORG_ID_1).param("period", "FOREVER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nouveauxDossiers.currentValue").value(1));
    }

    // ── Derniers dossiers : le filtre de l'écran est appliqué ──

    @Test
    void recentDossiers_aTraiter_returnsOnlyNewDossiers() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusDays(3));
        dossier(ORG_ID_1, DossierStatus.QUALIFIED, now.minusMinutes(1));
        dossier(ORG_ID_1, DossierStatus.WON, now.minusMinutes(2));

        mockMvc.perform(withTenantHeaders(get(RECENT_URL), ORG_ID_1).param("filter", "A_TRAITER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("NEW"));
    }

    @Test
    void recentDossiers_assignes_returnsOnlyTheCallersDossiers() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        Dossier mine = dossier(ORG_ID_1, DossierStatus.QUALIFIED, now.minusDays(1));
        mine.setAssignedTo("agent-moi");
        dossierRepository.save(mine);
        Dossier theirs = dossier(ORG_ID_1, DossierStatus.NEW, now.minusMinutes(1));
        theirs.setAssignedTo("agent-collegue");
        dossierRepository.save(theirs);
        dossier(ORG_ID_1, DossierStatus.NEW, now.minusMinutes(2));

        mockMvc.perform(
                        get(RECENT_URL)
                                .header("X-Org-Id", ORG_ID_1)
                                .with(asUser(ORG_ID_1, "agent-moi", "AGENT"))
                                .param("filter", "ASSIGNES"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(mine.getId()));
    }

    @Test
    void recentDossiers_recents_returnsTheFiveLatest() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < 7; i++) {
            dossier(ORG_ID_1, DossierStatus.QUALIFIED, now.minusHours(i + 1));
        }
        mockMvc.perform(withTenantHeaders(get(RECENT_URL), ORG_ID_1).param("filter", "RECENTS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
    }
}
