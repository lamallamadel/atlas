package com.example.backend.dossiermandate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.pieces.PieceCatalog;
import com.example.backend.repository.DossierRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Candidat retenu d'un mandat de location (SF-03 EX-CRM-087 à 089) : le mandat se relie au dossier
 * du locataire retenu, et l'étape « Dossier complet » se lit sur ses pièces. Critères CA-CRM-49 et
 * 50.
 *
 * <p>Aucun module à activer : la carte est ouverte à toutes les agences, comme la fiche du mandat.
 * Le cas « module coupé : 403 FEATURE_DISABLED » n'a donc pas d'objet ici.
 */
@BackendE2ETest
class DossierRetainedCandidateBackendE2ETest extends BaseBackendE2ETest {

    /** Agences propres au test : le réglage « mes dossiers » ne déborde pas sur les autres. */
    private static final String ORG = "ORG-RETAINED";

    private static final String OTHER = "ORG-RETAINED-2";
    private static final String READ_ONLY = "ORG-RETAINED-RO";

    private static final String RENT_MANDATE = DossierWorkflowCatalog.RENT_MANDATE;
    private static final String TENANT = DossierRetainedCandidateService.CANDIDATE_CASE_TYPE;

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private DossierRepository dossiers;
    @Autowired private EntityManager em;
    @Autowired private AgencyStates agencies;

    private RequestPostProcessor admin;
    private RequestPostProcessor amine;
    private RequestPostProcessor salma;

    @BeforeEach
    void users() throws Exception {
        admin = asUser(ORG, "admin-retained", "ADMIN");
        amine = asUser(ORG, "agent-amine", "AGENT");
        salma = asUser(ORG, "agent-salma", "AGENT");
        restrict(false);
    }

    @Test
    void CA_CRM_49_le_mandat_de_location_se_relie_au_dossier_du_candidat_retenu() throws Exception {
        Dossier landlord = dossier(ORG, RENT_MANDATE, "agent-amine", "Bailleur Tazi");
        Dossier tenant = dossier(ORG, TENANT, "agent-amine", "Locataire Idrissi");

        JsonNode empty = read(amine, landlord);
        assertThat(empty.get("candidate").isNull()).isTrue();
        assertThat(empty.get("completeStageReached").asBoolean()).isFalse();
        assertThat(empty.get("hint").asText()).isEqualTo("NONE");

        call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", tenant.getId())), amine)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidate.dossierId").value(tenant.getId()));

        JsonNode r = read(amine, landlord);
        JsonNode c = r.get("candidate");
        assertThat(c.get("dossierId").asLong()).isEqualTo(tenant.getId());
        assertThat(c.get("name").asText()).isEqualTo("Locataire Idrissi");
        assertThat(c.get("visible").asBoolean()).isTrue();
        assertThat(c.get("received").asInt()).isZero();
        assertThat(c.get("total").asInt()).isEqualTo(tenantPieces().size());
        assertThat(texts(c.get("missing")))
                .containsExactlyElementsOf(
                        tenantPieces().stream().map(PieceCatalog.Piece::label).toList());
        assertThat(c.get("complete").asBoolean()).isFalse();
        assertThat(r.get("retainedBy").asText()).isNotBlank();
        assertThat(r.get("retainedAt").asText()).isNotBlank();
        assertThat(r.get("hint").asText()).isEqualTo("NONE");

        // Historique du mandat : qui a retenu un candidat, sans le nommer.
        List<ActivityEntity> lines = lines(landlord.getId());
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).getType()).isEqualTo(ActivityType.CANDIDATE_RETAINED);
        assertThat(lines.get(0).getContent()).endsWith("a retenu un candidat");
        assertThat(lines.get(0).getContent()).doesNotContain("Idrissi");
        assertThat(String.valueOf(lines.get(0).getMetadata()))
                .doesNotContain(String.valueOf(tenant.getId()));

        // Un autre candidat le remplace : un seul candidat retenu à la fois.
        Dossier second = dossier(ORG, TENANT, "agent-amine", "Locataire Bennis");
        call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", second.getId())), amine)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidate.name").value("Locataire Bennis"));
        assertThat(rows(landlord.getId())).isEqualTo(1);
        assertThat(lines(landlord.getId())).hasSize(2);

        // Retiré : le mandat n'a plus de candidat retenu.
        call(ORG, delete(url(landlord)), amine)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidate").doesNotExist());
        assertThat(rows(landlord.getId())).isZero();
        List<ActivityEntity> after = lines(landlord.getId());
        assertThat(after).hasSize(3);
        assertThat(after.get(2).getType()).isEqualTo(ActivityType.CANDIDATE_RELEASED);
        assertThat(after)
                .allSatisfy(
                        line ->
                                assertThat(String.valueOf(line.getMetadata()))
                                        .doesNotContain("candidateDossierId"));
    }

    @Test
    void CA_CRM_50_l_etape_dossier_complet_se_lit_sur_les_pieces_du_candidat() throws Exception {
        Dossier landlord = dossier(ORG, RENT_MANDATE, "agent-amine", "Bailleur Tazi");
        Dossier tenant = dossier(ORG, TENANT, "agent-amine", "Locataire Idrissi");
        at(landlord, DossierWorkflowCatalog.APPLICATION_RECEIVED);
        call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", tenant.getId())), amine)
                .andExpect(status().isOk());

        // Toutes les pièces reçues sauf une.
        List<PieceCatalog.Piece> expected = tenantPieces();
        for (PieceCatalog.Piece piece : expected.subList(1, expected.size())) {
            seen(tenant, piece.code());
        }
        JsonNode partial = read(amine, landlord);
        assertThat(partial.at("/candidate/received").asInt()).isEqualTo(expected.size() - 1);
        assertThat(texts(partial.at("/candidate/missing")))
                .containsExactly(expected.get(0).label());
        assertThat(partial.get("hint").asText()).isEqualTo("NONE");

        // Les pièces informent, elles ne bloquent pas (R-CRM-14) : l'étape passe quand même, et
        // la carte le signale.
        at(landlord, DossierWorkflowCatalog.APPLICATION_COMPLETE);
        JsonNode early = read(amine, landlord);
        assertThat(early.get("completeStageReached").asBoolean()).isTrue();
        assertThat(early.get("hint").asText()).isEqualTo("PIECES_MISSING");

        // La dernière pièce arrive : plus rien à signaler, à cette étape comme aux suivantes.
        seen(tenant, expected.get(0).code());
        for (String code :
                List.of(
                        DossierWorkflowCatalog.APPLICATION_COMPLETE,
                        DossierWorkflowCatalog.LANDLORD_APPROVED,
                        DossierWorkflowCatalog.LEASE_SIGNED)) {
            at(landlord, code);
            JsonNode done = read(amine, landlord);
            assertThat(done.at("/candidate/complete").asBoolean()).isTrue();
            assertThat(done.at("/candidate/missing")).isEmpty();
            assertThat(done.get("completeStageReached").asBoolean()).isTrue();
            assertThat(done.get("hint").asText()).isEqualTo("NONE");
        }

        // Avant l'étape, des pièces toutes reçues invitent à la passer.
        at(landlord, DossierWorkflowCatalog.APPLICATION_RECEIVED);
        JsonNode ready = read(amine, landlord);
        assertThat(ready.get("completeStageReached").asBoolean()).isFalse();
        assertThat(ready.get("hint").asText()).isEqualTo("READY_FOR_COMPLETE");

        // L'étape atteinte sans candidat retenu se signale aussi.
        call(ORG, delete(url(landlord)), amine).andExpect(status().isOk());
        at(landlord, DossierWorkflowCatalog.APPLICATION_COMPLETE);
        assertThat(read(amine, landlord).get("hint").asText()).isEqualTo("NO_CANDIDATE");

        // Un mandat perdu ne signale plus rien.
        at(landlord, DossierStatusCodes.CRM_CLOSED_LOST);
        JsonNode lost = read(amine, landlord);
        assertThat(lost.get("completeStageReached").asBoolean()).isFalse();
        assertThat(lost.get("hint").asText()).isEqualTo("NONE");

        // Le service ne change jamais l'étape du mandat.
        assertThat(statusCode(landlord)).isEqualTo(DossierStatusCodes.CRM_CLOSED_LOST);
    }

    @Test
    void un_candidat_invalide_est_refuse_sans_rien_ecrire() throws Exception {
        Dossier landlord = dossier(ORG, RENT_MANDATE, "agent-amine", "Bailleur Tazi");
        Dossier tenant = dossier(ORG, TENANT, "agent-amine", "Locataire Idrissi");
        call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", tenant.getId())), amine)
                .andExpect(status().isOk());

        // Ni un acquéreur, ni un vendeur, ni un autre mandat, ni le mandat lui-même.
        for (String caseType : List.of("CRM_LEAD", "CRM_LEAD_BUY", "CRM_MANDATE_SALE")) {
            Dossier wrong = dossier(ORG, caseType, "agent-amine", "Client " + caseType);
            call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", wrong.getId())), amine)
                    .andExpect(status().isBadRequest());
        }
        call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", landlord.getId())), amine)
                .andExpect(status().isBadRequest());
        // Un locataire perdu ne se retient pas.
        Dossier lost = dossier(ORG, TENANT, "agent-amine", "Locataire perdu");
        at(lost, DossierStatusCodes.CRM_CLOSED_LOST);
        call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", lost.getId())), amine)
                .andExpect(status().isBadRequest());
        // Corps vide, illisible, dossier inconnu.
        call(ORG, json(put(url(landlord)), Map.of()), amine).andExpect(status().isBadRequest());
        call(ORG, put(url(landlord)).contentType(MediaType.APPLICATION_JSON).content("{"), amine)
                .andExpect(status().isBadRequest());
        call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", 987_654_321L)), amine)
                .andExpect(status().isNotFound());

        assertThat(read(amine, landlord).at("/candidate/dossierId").asLong())
                .isEqualTo(tenant.getId());
        assertThat(rows(landlord.getId())).isEqualTo(1);
        assertThat(lines(landlord.getId())).hasSize(1);

        // Le candidat retenu ne se désigne que sur un mandat de location.
        for (String caseType : List.of("CRM_MANDATE_SALE", "CRM_LEAD_RENT", "CRM_LEAD")) {
            Dossier other = dossier(ORG, caseType, "agent-amine", "Client " + caseType);
            call(ORG, get(url(other)), amine).andExpect(status().isConflict());
            call(ORG, get(url(other) + "/options"), amine).andExpect(status().isConflict());
            call(ORG, json(put(url(other)), Map.of("candidateDossierId", tenant.getId())), amine)
                    .andExpect(status().isConflict());
            call(ORG, delete(url(other)), amine).andExpect(status().isConflict());
            assertThat(rows(other.getId())).isZero();
        }
    }

    @Test
    void rejouer_la_meme_demande_n_ecrit_rien_de_plus() throws Exception {
        Dossier landlord = dossier(ORG, RENT_MANDATE, "agent-amine", "Bailleur Tazi");
        Dossier tenant = dossier(ORG, TENANT, "agent-amine", "Locataire Idrissi");
        for (int i = 0; i < 3; i++) {
            call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", tenant.getId())), amine)
                    .andExpect(status().isOk());
        }
        assertThat(rows(landlord.getId())).isEqualTo(1);
        assertThat(lines(landlord.getId())).hasSize(1);

        for (int i = 0; i < 2; i++) {
            call(ORG, delete(url(landlord)), amine).andExpect(status().isOk());
        }
        assertThat(rows(landlord.getId())).isZero();
        assertThat(lines(landlord.getId())).hasSize(2);
    }

    @Test
    void un_meme_candidat_peut_etre_retenu_sur_deux_biens_et_le_lien_suit_les_dossiers()
            throws Exception {
        Dossier first = dossier(ORG, RENT_MANDATE, "agent-amine", "Bailleur Tazi");
        Dossier second = dossier(ORG, RENT_MANDATE, "agent-amine", "Bailleur Alami");
        Dossier tenant = dossier(ORG, TENANT, "agent-amine", "Locataire Idrissi");
        for (Dossier landlord : List.of(first, second)) {
            call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", tenant.getId())), amine)
                    .andExpect(status().isOk());
        }
        assertThat(rows(first.getId()) + rows(second.getId())).isEqualTo(2);

        // Le dossier du candidat supprimé, le lien part avec lui.
        fresh();
        em.createNativeQuery("DELETE FROM dossier WHERE id = :id")
                .setParameter("id", tenant.getId())
                .executeUpdate();
        assertThat(rows(first.getId()) + rows(second.getId())).isZero();
        assertThat(read(amine, first).get("candidate").isNull()).isTrue();
    }

    @Test
    void les_candidats_proposes_sont_les_locataires_de_l_agence_ceux_du_bien_d_abord()
            throws Exception {
        Annonce flat =
                data.annonceBuilder()
                        .withOrgId(ORG)
                        .withTitle("Appartement Malabata")
                        .withCategory("APARTMENT")
                        .withType(AnnonceType.RENT)
                        .withSurface(80.0)
                        .withCity("Tanger")
                        .withPrice(new BigDecimal("7500"))
                        .withCurrency("MAD")
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .persist();
        Dossier landlord = dossier(ORG, RENT_MANDATE, "agent-amine", "Bailleur Tazi");
        landlord.setAnnonceId(flat.getId());
        dossiers.saveAndFlush(landlord);

        Dossier elsewhere = dossier(ORG, TENANT, "agent-amine", "Locataire Ailleurs");
        Dossier onListing = dossier(ORG, TENANT, "agent-amine", "Locataire Malabata");
        onListing.setAnnonceId(flat.getId());
        dossiers.saveAndFlush(onListing);
        Dossier lost = dossier(ORG, TENANT, "agent-amine", "Locataire Perdu");
        at(lost, DossierStatusCodes.CRM_CLOSED_LOST);
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine", "Acquéreur Fassi");
        Dossier foreign = dossier(OTHER, TENANT, "admin-autre", "Locataire Autre Agence");
        Dossier colleague = dossier(ORG, TENANT, "agent-salma", "Locataire De Salma");

        JsonNode all = json(call(ORG, get(url(landlord) + "/options"), amine));
        List<Long> ids = ids(all);
        assertThat(ids).contains(elsewhere.getId(), onListing.getId(), colleague.getId());
        assertThat(ids).doesNotContain(lost.getId(), buyer.getId(), foreign.getId());
        // Celui qui porte sur l'annonce du bien vient en premier.
        assertThat(ids.get(0)).isEqualTo(onListing.getId());
        assertThat(all.get(0).get("onListing").asBoolean()).isTrue();
        assertThat(all.get(0).get("retained").asBoolean()).isFalse();

        JsonNode filtered =
                json(call(ORG, get(url(landlord) + "/options").param("q", "ailleurs"), amine));
        assertThat(ids(filtered)).containsExactly(elsewhere.getId());
        assertThat(filtered.get(0).get("onListing").asBoolean()).isFalse();

        // Le candidat déjà retenu est marqué.
        call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", elsewhere.getId())), amine)
                .andExpect(status().isOk());
        JsonNode marked =
                json(call(ORG, get(url(landlord) + "/options").param("q", "ailleurs"), amine));
        assertThat(marked.get(0).get("retained").asBoolean()).isTrue();

        // Un agent borné à ses dossiers ne se voit pas proposer ceux d'un collègue.
        restrict(true);
        try {
            List<Long> own = ids(json(call(ORG, get(url(landlord) + "/options"), amine)));
            assertThat(own).contains(elsewhere.getId(), onListing.getId());
            assertThat(own).doesNotContain(colleague.getId());
        } finally {
            restrict(false);
        }
    }

    @Test
    void un_role_sans_acces_aux_dossiers_est_refuse() throws Exception {
        Dossier landlord = dossier(ORG, RENT_MANDATE, "agent-amine", "Bailleur Tazi");
        Dossier tenant = dossier(ORG, TENANT, "agent-amine", "Locataire Idrissi");
        RequestPostProcessor accountant = asUser(ORG, "comptable-retained", "ACCOUNTANT");

        call(ORG, get(url(landlord)), accountant).andExpect(status().isForbidden());
        call(ORG, get(url(landlord) + "/options"), accountant).andExpect(status().isForbidden());
        call(
                        ORG,
                        json(put(url(landlord)), Map.of("candidateDossierId", tenant.getId())),
                        accountant)
                .andExpect(status().isForbidden());
        call(ORG, delete(url(landlord)), accountant).andExpect(status().isForbidden());
        assertThat(rows(landlord.getId())).isZero();
    }

    @Test
    void le_dossier_d_une_autre_agence_est_introuvable() throws Exception {
        Dossier landlord = dossier(ORG, RENT_MANDATE, "agent-amine", "Bailleur Tazi");
        Dossier tenant = dossier(ORG, TENANT, "agent-amine", "Locataire Idrissi");
        call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", tenant.getId())), amine)
                .andExpect(status().isOk());
        RequestPostProcessor stranger = asUser(OTHER, "admin-autre", "ADMIN");
        Dossier theirs = dossier(OTHER, TENANT, "admin-autre", "Locataire Autre Agence");
        Dossier theirMandate = dossier(OTHER, RENT_MANDATE, "admin-autre", "Bailleur Autre");

        // Le mandat d'une autre agence : 404 en lecture comme en écriture.
        call(OTHER, get(url(landlord)), stranger).andExpect(status().isNotFound());
        call(OTHER, get(url(landlord) + "/options"), stranger).andExpect(status().isNotFound());
        call(
                        OTHER,
                        json(put(url(landlord)), Map.of("candidateDossierId", theirs.getId())),
                        stranger)
                .andExpect(status().isNotFound());
        call(OTHER, delete(url(landlord)), stranger).andExpect(status().isNotFound());
        // Le candidat d'une autre agence : 404, sur son propre mandat comme sur celui d'ici.
        call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", theirs.getId())), amine)
                .andExpect(status().isNotFound());
        call(
                        OTHER,
                        json(put(url(theirMandate)), Map.of("candidateDossierId", tenant.getId())),
                        stranger)
                .andExpect(status().isNotFound());

        assertThat(read(amine, landlord).at("/candidate/dossierId").asLong())
                .isEqualTo(tenant.getId());
        assertThat(rows(theirMandate.getId())).isZero();
    }

    @Test
    void un_agent_borne_a_ses_dossiers_ne_lit_ni_ne_retient_le_dossier_d_un_collegue()
            throws Exception {
        Dossier landlord = dossier(ORG, RENT_MANDATE, "agent-amine", "Bailleur Tazi");
        Dossier ofSalma = dossier(ORG, TENANT, "agent-salma", "Locataire De Salma");
        Dossier ofAmine = dossier(ORG, TENANT, "agent-amine", "Locataire Idrissi");
        // Avant le réglage, le responsable retient pour Amine le candidat que suit Salma.
        call(ORG, json(put(url(landlord)), Map.of("candidateDossierId", ofSalma.getId())), admin)
                .andExpect(status().isOk());
        restrict(true);
        try {
            // Salma ne trouve pas le mandat d'Amine.
            call(ORG, get(url(landlord)), salma).andExpect(status().isNotFound());
            call(ORG, get(url(landlord) + "/options"), salma).andExpect(status().isNotFound());
            call(
                            ORG,
                            json(put(url(landlord)), Map.of("candidateDossierId", ofSalma.getId())),
                            salma)
                    .andExpect(status().isNotFound());
            call(ORG, delete(url(landlord)), salma).andExpect(status().isNotFound());

            // Amine lit son mandat : un candidat est retenu, sans nom, sans numéro, sans pièces.
            JsonNode masked = read(amine, landlord);
            assertThat(masked.at("/candidate/visible").asBoolean()).isFalse();
            assertThat(masked.at("/candidate/dossierId").isNull()).isTrue();
            assertThat(masked.at("/candidate/name").isNull()).isTrue();
            assertThat(masked.at("/candidate/total").asInt()).isZero();
            assertThat(masked.toString()).doesNotContain("De Salma");

            // Amine ne peut pas retenir un dossier qu'il n'a pas le droit de lire.
            Dossier other = dossier(ORG, RENT_MANDATE, "agent-amine", "Bailleur Alami");
            call(ORG, json(put(url(other)), Map.of("candidateDossierId", ofSalma.getId())), amine)
                    .andExpect(status().isNotFound());
            assertThat(rows(other.getId())).isZero();

            // Il peut en revanche le remplacer par l'un des siens.
            call(
                            ORG,
                            json(put(url(landlord)), Map.of("candidateDossierId", ofAmine.getId())),
                            amine)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.candidate.name").value("Locataire Idrissi"));
        } finally {
            restrict(false);
        }
    }

    @Test
    void une_agence_en_lecture_seule_n_ecrit_rien() throws Exception {
        RequestPostProcessor reader = asUser(READ_ONLY, "admin-ro", "ADMIN");
        agencies.active(READ_ONLY);
        Dossier landlord = dossier(READ_ONLY, RENT_MANDATE, "admin-ro", "Bailleur Tazi");
        Dossier tenant = dossier(READ_ONLY, TENANT, "admin-ro", "Locataire Idrissi");
        Dossier second = dossier(READ_ONLY, TENANT, "admin-ro", "Locataire Bennis");
        call(
                        READ_ONLY,
                        json(put(url(landlord)), Map.of("candidateDossierId", tenant.getId())),
                        reader)
                .andExpect(status().isOk());
        agencies.readOnly(READ_ONLY);
        try {
            call(
                            READ_ONLY,
                            json(put(url(landlord)), Map.of("candidateDossierId", second.getId())),
                            reader)
                    .andExpect(status().isPaymentRequired())
                    .andExpect(jsonPath("$.detail").value(startsWith("SUBSCRIPTION_READ_ONLY")));
            call(READ_ONLY, delete(url(landlord)), reader)
                    .andExpect(status().isPaymentRequired())
                    .andExpect(jsonPath("$.detail").value(startsWith("SUBSCRIPTION_READ_ONLY")));
            // La lecture reste possible.
            call(READ_ONLY, get(url(landlord)), reader)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.candidate.dossierId").value(tenant.getId()));
        } finally {
            agencies.active(READ_ONLY);
        }
    }

    // ------------------------------------------------------------------ outils

    private static String url(Dossier d) {
        return "/api/v1/dossiers/" + d.getId() + "/retained-candidate";
    }

    private JsonNode read(RequestPostProcessor user, Dossier d) throws Exception {
        return json(call(d.getOrgId(), get(url(d)), user).andExpect(status().isOk()));
    }

    /** Pièces attendues d'un locataire, lues dans le modèle : aucune liste recopiée ici. */
    private static List<PieceCatalog.Piece> tenantPieces() {
        return PieceCatalog.model(TENANT);
    }

    /** Pièce déclarée vue sur place, par la route de la carte « Pièces ». */
    private void seen(Dossier d, String code) throws Exception {
        call(ORG, put("/api/v1/dossiers/" + d.getId() + "/pieces/" + code + "/seen"), amine)
                .andExpect(status().isOk());
    }

    /** Dossier à la première étape du workflow de son type. */
    private Dossier dossier(String org, String caseType, String agent, String name) {
        DossierWorkflow workflow = workflow(caseType);
        String code = workflow.initialState();
        Dossier d =
                data.dossierBuilder()
                        .withOrgId(org)
                        .withLeadName(name)
                        .withCaseType(caseType)
                        .withStatus(
                                DossierStatusCodes.project(code, workflow.state(code).orElse(null)))
                        .persist();
        d.setStatusCode(code);
        d.setAssignedTo(agent);
        return dossiers.saveAndFlush(d);
    }

    /** Place le dossier à une étape de son parcours, sans passer par les transitions. */
    private void at(Dossier d, String code) {
        fresh();
        DossierWorkflow workflow = workflow(d.getCaseType());
        assertThat(workflow.hasState(code)).as("étape %s du parcours", code).isTrue();
        DossierStatus status = DossierStatusCodes.project(code, workflow.state(code).orElse(null));
        em.createQuery(
                        "UPDATE Dossier d SET d.statusCode = :code, d.status = :status WHERE d.id ="
                                + " :id")
                .setParameter("code", code)
                .setParameter("status", status)
                .setParameter("id", d.getId())
                .executeUpdate();
        fresh();
    }

    private String statusCode(Dossier d) {
        fresh();
        return (String)
                em.createNativeQuery("SELECT status_code FROM dossier WHERE id = :id")
                        .setParameter("id", d.getId())
                        .getSingleResult();
    }

    private static DossierWorkflow workflow(String caseType) {
        return DossierWorkflowCatalog.systemWorkflow(DossierStatusCodes.effectiveCaseType(caseType))
                .orElseThrow();
    }

    private long rows(long dossierId) {
        fresh();
        return ((Number)
                        em.createNativeQuery(
                                        "SELECT COUNT(*) FROM dossier_retained_candidate WHERE"
                                                + " dossier_id = :id")
                                .setParameter("id", dossierId)
                                .getSingleResult())
                .longValue();
    }

    private List<ActivityEntity> lines(long id) {
        fresh();
        return em.createQuery(
                        "SELECT a FROM ActivityEntity a WHERE a.dossier.id = :id AND a.type IN"
                                + " :types ORDER BY a.id",
                        ActivityEntity.class)
                .setParameter("id", id)
                .setParameter(
                        "types",
                        List.of(ActivityType.CANDIDATE_RETAINED, ActivityType.CANDIDATE_RELEASED))
                .getResultList();
    }

    private static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asText()));
        return out;
    }

    private static List<Long> ids(JsonNode array) {
        List<Long> out = new ArrayList<>();
        array.forEach(n -> out.add(n.get("dossierId").asLong()));
        return out;
    }

    private void restrict(boolean on) throws Exception {
        call(
                        ORG,
                        json(
                                put("/api/v1/team/settings"),
                                Map.of("restrictAgentsToOwnDossiers", on)),
                        admin)
                .andExpect(status().isOk());
        fresh();
    }

    private void fresh() {
        em.flush();
        em.clear();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, Object body)
            throws Exception {
        return b.contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(
                r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private ResultActions call(
            String org, MockHttpServletRequestBuilder b, RequestPostProcessor user)
            throws Exception {
        fresh();
        return mockMvc.perform(b.header(TENANT_HEADER, org).with(user));
    }
}
