package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.owner.OwnerAnnonceService;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** SF-26, EX-PLT-011 et EX-PLT-012 : les signalements vus et tranchés par l'équipe Atlas. */
@BackendE2ETest
class ReportedListingsBackendE2ETest extends BaseBackendE2ETest {

    private static final String QUEUE = "/api/v1/admin/reported-listings";
    private static final String PLATFORM = "sig-plateforme";
    private static final String AGENCY = "sig-agence";
    private static final String OWNER = "sig-particulier";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private OrganizationRepository organizations;
    @Autowired private AnnonceRepository annonces;
    @Autowired private PlatformJournal journal;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager em;

    private Annonce agencyListing;
    private Annonce ownerListing;

    @BeforeEach
    void listings() {
        organization(AGENCY, OrganizationEntity.TYPE_AGENCY, "Agence signalée");
        organization(OWNER, OrganizationEntity.TYPE_OWNER, "Nadia I.");
        agencyListing = published(AGENCY);
        ownerListing = published(OWNER);
        ownerListing.setPublisherKind(OwnerAnnonceService.PUBLISHER_OWNER);
        ownerListing.setModerationStatus(OwnerAnnonceService.MOD_APPROVED);
        annonces.saveAndFlush(ownerListing);
    }

    private void organization(String orgId, String type, String name) {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(orgId);
        o.setOrgType(type);
        o.setDisplayName(name);
        organizations.saveAndFlush(o);
    }

    /** Assez complète pour être republiée : le seul obstacle testé est la décision d'Atlas. */
    private Annonce published(String orgId) {
        return data.annonceBuilder().withOrgId(orgId).withStatus(AnnonceStatus.PUBLISHED).persist();
    }

    private void report(Annonce a, String reason, String ip) throws Exception {
        mockMvc.perform(
                        post("/api/v1/portal/annonces/{id}/reports", a.getId())
                                .header("CF-Connecting-IP", ip)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                Map.of("reasonCode", reason, "comment", "Faux"))))
                .andExpect(status().isCreated());
    }

    /** Signalement fait depuis la fenêtre de l'assistant du portail (SF-33, EX-AGT-114). */
    private ResultActions reportFrom(Annonce a, String origin, String ip) throws Exception {
        return mockMvc.perform(
                post("/api/v1/portal/annonces/{id}/reports", a.getId())
                        .header("CF-Connecting-IP", ip)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                objectMapper.writeValueAsString(
                                        Map.of("reasonCode", "REPORT_FRAUD", "origin", origin))));
    }

    private ResultActions queue(String query, String role) throws Exception {
        em.flush();
        em.clear();
        return mockMvc.perform(
                get(QUEUE + query)
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "mod-1", role)));
    }

    private ResultActions atlas(String action, Annonce a, String text) throws Exception {
        em.flush();
        em.clear();
        return mockMvc.perform(
                (switch (action) {
                            case "suspend" ->
                                    post(
                                            "/api/v1/admin/reported-listings/"
                                                    + a.getId()
                                                    + "/suspend");
                            case "dismiss" ->
                                    post(
                                            "/api/v1/admin/reported-listings/"
                                                    + a.getId()
                                                    + "/dismiss");
                            default ->
                                    post(
                                            "/api/v1/admin/reported-listings/"
                                                    + a.getId()
                                                    + "/release");
                        })
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "mod-1", "MODERATOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", text))));
    }

    private ResultActions agency(String path, Object body) throws Exception {
        em.flush();
        em.clear();
        return mockMvc.perform(
                (body == null
                                ? get(path)
                                : post(path)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(body)))
                        .header(TENANT_HEADER, AGENCY)
                        .with(asUser(AGENCY, "patron", "ADMIN")));
    }

    private ResultActions republish() throws Exception {
        return agency(
                "/api/v1/annonces/" + agencyListing.getId() + "/transitions",
                Map.of("transitionCode", "ANN_T_PUBLISH"));
    }

    private AnnonceStatus statusOf(Annonce a) {
        em.flush();
        em.clear();
        return annonces.findById(a.getId()).orElseThrow().getStatus();
    }

    private long reportId(Annonce a) {
        return jdbc.queryForObject(
                "select max(id) from annonce_report where annonce_id = ?", Long.class, a.getId());
    }

    @Test
    void atlasSeesEveryReportedListingOldestFirstWithoutTheVisitorsAddress() throws Exception {
        report(ownerListing, "REPORT_FRAUD", "196.2.0.1");
        report(agencyListing, "REPORT_SPAM", "196.2.0.2");
        report(ownerListing, "REPORT_OTHER", "196.2.0.3");

        for (String role : List.of("MODERATOR", "SUPER_ADMIN")) {
            queue("?view=OPEN", role)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].annonceId").value(ownerListing.getId()))
                    .andExpect(jsonPath("$.content[0].privateOwner").value(true))
                    .andExpect(jsonPath("$.content[0].organizationName").value("Nadia I."))
                    .andExpect(jsonPath("$.content[0].reports", hasSize(2)))
                    .andExpect(jsonPath("$.content[0].reports[0].ipAddress").doesNotExist())
                    .andExpect(jsonPath("$.content[1].privateOwner").value(false));
        }
        queue("", "ADMIN").andExpect(status().isForbidden());
        queue("?view=INCONNUE", "MODERATOR").andExpect(status().isBadRequest());
    }

    /**
     * SF-33, CA-AGT-023 et EX-AGT-114 : un signalement fait depuis la conversation arrive dans la
     * file du modérateur, comme celui de la fiche, avec son origine.
     */
    @Test
    void aReportMadeFromTheAssistantReachesTheModeratorsQueueWithItsOrigin() throws Exception {
        reportFrom(ownerListing, "ASSISTANT", "196.2.1.1").andExpect(status().isCreated());
        report(agencyListing, "REPORT_SPAM", "196.2.1.2");

        queue("?view=OPEN", "MODERATOR")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].annonceId").value(ownerListing.getId()))
                .andExpect(jsonPath("$.content[0].reports", hasSize(1)))
                .andExpect(jsonPath("$.content[0].reports[0].reasonCode").value("REPORT_FRAUD"))
                .andExpect(jsonPath("$.content[0].reports[0].origin").value("ASSISTANT"))
                // Rien de la conversation ne suit le signalement.
                .andExpect(jsonPath("$.content[0].reports[0].comment").doesNotExist())
                // Sans origine dite, le signalement vient de la fiche.
                .andExpect(jsonPath("$.content[1].reports[0].origin").value("LISTING"));
    }

    @Test
    void aReportWithAnUnknownOriginIsRefusedAndNothingIsKept() throws Exception {
        reportFrom(ownerListing, "AILLEURS", "196.2.1.3")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("ORIGIN_INVALID")));

        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from annonce_report where annonce_id = ?",
                                Long.class,
                                ownerListing.getId()))
                .isZero();
        queue("?view=ALL", "MODERATOR").andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void aPrivateOwnersReportIsDismissedByAtlas() throws Exception {
        report(ownerListing, "REPORT_OTHER", "196.2.0.1");
        report(ownerListing, "REPORT_SPAM", "196.2.0.2");

        atlas("dismiss", ownerListing, " ").andExpect(status().isBadRequest());
        atlas("dismiss", ownerListing, "Annonce contrôlée").andExpect(status().isOk());

        assertThat(statusOf(ownerListing)).isEqualTo(AnnonceStatus.PUBLISHED);
        queue("?view=OPEN", "MODERATOR").andExpect(jsonPath("$.totalElements").value(0));
        atlas("dismiss", ownerListing, "Encore")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("NO_OPEN_REPORT")));
        assertThat(journal.search(OWNER, "REPORT_DISMISSED", PageRequest.of(0, 5))).hasSize(1);
    }

    @Test
    void anAgencysOpenReportStaysItsOwnToDismiss() throws Exception {
        report(agencyListing, "REPORT_OTHER", "196.2.0.1");

        atlas("dismiss", agencyListing, "Rien à signaler")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("AGENCY_DECIDES")));
    }

    @Test
    void atlasSuspendsEvenAfterTheAgencyDismissedAndTheAgencyCannotRepublish() throws Exception {
        report(agencyListing, "REPORT_FRAUD", "196.2.0.1");
        agency(
                        "/api/v1/annonce-reports/" + reportId(agencyListing) + "/close",
                        Map.of("resolution", "DISMISSED"))
                .andExpect(status().isOk());
        queue("?view=DISMISSED", "MODERATOR")
                .andExpect(jsonPath("$.content[0].annonceId").value(agencyListing.getId()));

        atlas("suspend", agencyListing, "").andExpect(status().isBadRequest());
        assertThat(statusOf(agencyListing)).isEqualTo(AnnonceStatus.PUBLISHED);
        atlas("suspend", agencyListing, "Ce bien n'existe pas à cette adresse")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.holdMessage").value("Ce bien n'existe pas à cette adresse"));
        atlas("suspend", agencyListing, "Encore").andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/portal/annonces/" + agencyListing.getId()))
                .andExpect(status().isNotFound());
        republish()
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("équipe Atlas")));
        assertThat(statusOf(agencyListing)).isEqualTo(AnnonceStatus.SUSPENDED);

        // L'agence lit le message, pas le nom de la personne qui a décidé.
        agency("/api/v1/annonces/" + agencyListing.getId() + "/publication", null)
                .andExpect(
                        jsonPath("$.platformHold.message")
                                .value("Ce bien n'existe pas à cette adresse"))
                .andExpect(jsonPath("$.suspension.by").value("Équipe Atlas"));
        agency("/api/v1/annonces/" + agencyListing.getId(), null)
                .andExpect(jsonPath("$.updatedBy").value("Équipe Atlas"));
        queue("?view=DISMISSED", "MODERATOR").andExpect(jsonPath("$.totalElements").value(0));
        queue("?view=HELD", "MODERATOR").andExpect(jsonPath("$.totalElements").value(1));
        assertThat(journal.search(AGENCY, "LISTING_SUSPENDED", PageRequest.of(0, 5))).hasSize(1);
    }

    @Test
    void suspendingClosesTheOpenReportsInTheNameOfAtlas() throws Exception {
        report(agencyListing, "REPORT_FRAUD", "196.2.0.1");
        report(agencyListing, "REPORT_SPAM", "196.2.0.2");

        atlas("suspend", agencyListing, "Contenu interdit").andExpect(status().isOk());

        agency("/api/v1/annonces/" + agencyListing.getId() + "/reports", null)
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].status").value("CLOSED"))
                .andExpect(jsonPath("$[0].resolution").value("ANNONCE_SUSPENDED"))
                .andExpect(jsonPath("$[0].closedBy").value("Équipe Atlas"));
    }

    @Test
    void aListingPausedByTheAgencyIsHeldToo() throws Exception {
        report(agencyListing, "REPORT_FRAUD", "196.2.0.1");
        agency(
                        "/api/v1/annonces/" + agencyListing.getId() + "/transitions",
                        Map.of("transitionCode", "ANN_T_SUSPEND", "reasonCode", "OWNER_PAUSE"))
                .andExpect(status().isOk());

        atlas("suspend", agencyListing, "Annonce fictive").andExpect(status().isOk());
        republish().andExpect(status().isBadRequest());
    }

    @Test
    void releasingLetsTheAgencyRepublishButPublishesNothing() throws Exception {
        report(agencyListing, "REPORT_FRAUD", "196.2.0.1");
        atlas("release", agencyListing, "Erreur").andExpect(status().isConflict());
        atlas("suspend", agencyListing, "Adresse à corriger").andExpect(status().isOk());

        atlas("release", agencyListing, "Adresse corrigée")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.heldAt").isEmpty());

        assertThat(statusOf(agencyListing)).isEqualTo(AnnonceStatus.SUSPENDED);
        agency("/api/v1/annonces/" + agencyListing.getId() + "/publication", null)
                .andExpect(jsonPath("$.platformHold").isEmpty());
        assertThat(journal.search(AGENCY, "LISTING_RELEASED", PageRequest.of(0, 5))).hasSize(1);
    }

    @Test
    void onlyAReportedListingCanBeSuspended() throws Exception {
        atlas("suspend", agencyListing, "Sans signalement")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail", containsString("LISTING_NOT_REPORTED")));
        assertThat(statusOf(agencyListing)).isEqualTo(AnnonceStatus.PUBLISHED);
    }

    @Test
    void aHeldPrivateListingComesBackThroughModeration() throws Exception {
        report(ownerListing, "REPORT_FRAUD", "196.2.0.1");
        atlas("suspend", ownerListing, "Photos d'un autre bien").andExpect(status().isOk());

        Annonce held = annonces.findById(ownerListing.getId()).orElseThrow();
        assertThat(held.getModerationStatus()).isEqualTo(OwnerAnnonceService.MOD_REJECTED);
        assertThat(held.getModerationNote()).isEqualTo("Photos d'un autre bien");

        // Le propriétaire l'a renvoyée : la modération voit pourquoi, et sa validation lève tout.
        held.setModerationStatus(OwnerAnnonceService.MOD_PENDING);
        annonces.saveAndFlush(held);
        mockMvc.perform(
                        get("/api/v1/admin/moderation/owner-annonces")
                                .header(TENANT_HEADER, PLATFORM)
                                .with(asUser(PLATFORM, "mod-1", "MODERATOR")))
                .andExpect(
                        jsonPath("$[?(@.id == %d)].holdMessage", ownerListing.getId())
                                .value("Photos d'un autre bien"));
    }
}
