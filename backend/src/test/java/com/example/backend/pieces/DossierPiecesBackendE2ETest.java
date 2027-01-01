package com.example.backend.pieces;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MandateDocumentEntity;
import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MandateDocumentRepository;
import com.example.backend.repository.MandateRepository;
import com.example.backend.repository.PropertyRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.hibernate.Session;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Pièces attendues d'un dossier (SF-03 EX-CRM-058 à 062, lot 6) : la liste par type, les trois
 * façons de recevoir une pièce, le rattachement d'un document et l'avancement dans le résumé.
 * Critères CA-CRM-22 à 25.
 *
 * <p>Pas de module à activer pour ces routes : le cas 403 FEATURE_DISABLED est sans objet.
 */
@BackendE2ETest
class DossierPiecesBackendE2ETest extends BaseBackendE2ETest {

    /** Agences propres au test : le réglage « mes dossiers » ne déborde pas sur les autres. */
    private static final String ORG = "ORG-PIECES";

    private static final String OTHER = "ORG-PIECES-2";
    private static final String READ_ONLY = "ORG-PIECES-RO";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private DossierRepository dossiers;
    @Autowired private MandateRepository mandates;
    @Autowired private MandateDocumentRepository mandateDocuments;
    @Autowired private PropertyRepository properties;
    @Autowired private EntityManager em;
    @Autowired private AgencyStates agencies;

    private RequestPostProcessor admin;
    private RequestPostProcessor amine;
    private RequestPostProcessor salma;

    @BeforeEach
    void users() throws Exception {
        admin = asUser(ORG, "admin-pieces", "ADMIN");
        amine = asUser(ORG, "agent-amine", "AGENT");
        salma = asUser(ORG, "agent-salma", "AGENT");
        restrict(false);
    }

    @Test
    void chaque_type_a_ses_pieces_dans_l_ordre_du_modele() throws Exception {
        assertThat(codes(pieces(amine, dossier(ORG, "CRM_LEAD_BUY", "agent-amine"))))
                .containsExactly("ID_CARD", "BANK_AGREEMENT", "DOWN_PAYMENT_PROOF");
        assertThat(codes(pieces(amine, dossier(ORG, "CRM_LEAD_RENT", "agent-amine"))))
                .containsExactly("ID_CARD", "WORK_CONTRACT", "PAYSLIPS", "SALARY_CERTIFICATE");
        assertThat(codes(pieces(amine, dossier(ORG, "CRM_MANDATE_SALE", "agent-amine"))))
                .containsExactly(
                        "LAND_TITLE",
                        "CADASTRAL_PLAN",
                        "SYNDIC_CERTIFICATE",
                        "OWNER_ID",
                        "SIGNED_MANDATE");
        assertThat(codes(pieces(amine, dossier(ORG, "CRM_MANDATE_RENT", "agent-amine"))))
                .containsExactly("LAND_TITLE", "SYNDIC_CERTIFICATE", "OWNER_ID", "SIGNED_MANDATE");

        JsonNode buyer = pieces(amine, dossier(ORG, "CRM_LEAD_BUY", "agent-amine"));
        assertThat(buyer.get("total").asInt()).isEqualTo(3);
        assertThat(buyer.get("received").asInt()).isZero();
        assertThat(buyer.at("/pieces/0/label").asText()).isEqualTo("Pièce d'identité (CIN)");
        assertThat(buyer.at("/pieces/0/received").asBoolean()).isFalse();
        assertThat(buyer.at("/pieces/0/source").isNull()).isTrue();
    }

    @Test
    void un_prospect_n_a_aucune_piece_attendue() throws Exception {
        Dossier prospect = dossier(ORG, "CRM_LEAD", "agent-amine");
        JsonNode p = pieces(amine, prospect);
        assertThat(p.get("total").asInt()).isZero();
        assertThat(p.get("pieces")).isEmpty();
        // Aucune pièce à déclarer non plus.
        call(ORG, put(seenUrl(prospect.getId(), "ID_CARD")), amine)
                .andExpect(status().isBadRequest());
    }

    @Test
    void un_document_depose_pour_une_piece_la_fait_recevoir_et_sa_suppression_la_rend()
            throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        long document = upload(ORG, amine, buyer.getId(), "ID_CARD");

        JsonNode p = pieces(amine, buyer);
        assertThat(p.get("received").asInt()).isEqualTo(1);
        JsonNode id = piece(p, "ID_CARD");
        assertThat(id.get("received").asBoolean()).isTrue();
        assertThat(id.get("source").asText()).isEqualTo("DOCUMENT");
        assertThat(id.at("/documents/0/id").asLong()).isEqualTo(document);
        assertThat(id.at("/documents/0/fileName").asText()).isEqualTo("cin.pdf");
        // Le rattachement ne partage rien avec le client (EX-CRM-061).
        call(ORG, get("/api/v1/documents/" + document), amine)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pieceCode").value("ID_CARD"))
                .andExpect(jsonPath("$.sharedWithClient").value(false));

        // Deux documents peuvent servir la même pièce : elle ne compte qu'une fois.
        upload(ORG, amine, buyer.getId(), "ID_CARD");
        assertThat(pieces(amine, buyer).get("received").asInt()).isEqualTo(1);
        assertThat(piece(pieces(amine, buyer), "ID_CARD").get("documents")).hasSize(2);

        for (JsonNode d : piece(pieces(amine, buyer), "ID_CARD").get("documents")) {
            call(ORG, delete("/api/v1/documents/" + d.get("id").asLong()), amine)
                    .andExpect(status().isNoContent());
        }
        JsonNode after = pieces(amine, buyer);
        assertThat(after.get("received").asInt()).isZero();
        assertThat(piece(after, "ID_CARD").get("received").asBoolean()).isFalse();
    }

    @Test
    void un_depot_pour_une_piece_que_le_type_n_attend_pas_est_refuse() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        // « Titre foncier » est une pièce des mandats, pas d'un acquéreur.
        mockMvc.perform(
                        multipart("/api/v1/documents/upload")
                                .file(pdf())
                                .param("dossierId", buyer.getId().toString())
                                .param("pieceCode", "LAND_TITLE")
                                .header(TENANT_HEADER, ORG)
                                .with(amine))
                .andExpect(status().isBadRequest());
        assertThat(documents(buyer.getId())).isZero();
    }

    @Test
    void un_document_se_rattache_et_se_detache_apres_coup() throws Exception {
        Dossier tenant = dossier(ORG, "CRM_LEAD_RENT", "agent-amine");
        long document = upload(ORG, amine, tenant.getId(), null);
        assertThat(pieces(amine, tenant).get("received").asInt()).isZero();

        attach(ORG, amine, document, "PAYSLIPS")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pieceCode").value("PAYSLIPS"));
        assertThat(piece(pieces(amine, tenant), "PAYSLIPS").get("source").asText())
                .isEqualTo("DOCUMENT");
        // Rejouée, la demande ne change rien.
        attach(ORG, amine, document, "PAYSLIPS").andExpect(status().isOk());
        assertThat(pieces(amine, tenant).get("received").asInt()).isEqualTo(1);

        // Pièce d'un autre type : refusée, le rattachement en place est gardé.
        attach(ORG, amine, document, "LAND_TITLE").andExpect(status().isBadRequest());
        assertThat(pieces(amine, tenant).get("received").asInt()).isEqualTo(1);

        attach(ORG, amine, document, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pieceCode").doesNotExist());
        assertThat(pieces(amine, tenant).get("received").asInt()).isZero();
    }

    @Test
    void le_rattachement_suit_les_droits_du_document() throws Exception {
        Dossier mine = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        Dossier hers = dossier(ORG, "CRM_LEAD_BUY", "agent-salma");
        long myDocument = upload(ORG, amine, mine.getId(), null);
        long herDocument = upload(ORG, salma, hers.getId(), null);

        attach(ORG, asUser(ORG, "owner-1", "OWNER"), myDocument, "ID_CARD")
                .andExpect(status().isForbidden());
        attach(OTHER, asUser(OTHER, "admin-autre", "ADMIN"), myDocument, "ID_CARD")
                .andExpect(status().isNotFound());
        restrict(true);
        try {
            attach(ORG, amine, herDocument, "ID_CARD").andExpect(status().isNotFound());
            attach(ORG, amine, myDocument, "ID_CARD").andExpect(status().isOk());
        } finally {
            restrict(false);
        }
        assertThat(pieces(admin, hers).get("received").asInt()).isZero();
        assertThat(pieces(admin, mine).get("received").asInt()).isEqualTo(1);
    }

    @Test
    void une_agence_en_lecture_seule_ne_rattache_rien() throws Exception {
        RequestPostProcessor reader = asUser(READ_ONLY, "admin-ro", "ADMIN");
        agencies.active(READ_ONLY);
        Dossier buyer = dossier(READ_ONLY, "CRM_LEAD_BUY", "admin-ro");
        long document = upload(READ_ONLY, reader, buyer.getId(), null);
        agencies.readOnly(READ_ONLY);
        try {
            attach(READ_ONLY, reader, document, "ID_CARD").andExpect(status().isPaymentRequired());
            call(READ_ONLY, put(seenUrl(buyer.getId(), "ID_CARD")), reader)
                    .andExpect(status().isPaymentRequired())
                    .andExpect(
                            jsonPath("$.detail")
                                    .value(
                                            org.hamcrest.Matchers.startsWith(
                                                    "SUBSCRIPTION_READ_ONLY")));
            call(READ_ONLY, delete(seenUrl(buyer.getId(), "ID_CARD")), reader)
                    .andExpect(status().isPaymentRequired());
            // La lecture reste ouverte.
            call(READ_ONLY, get(url(buyer.getId())), reader)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.received").value(0));
        } finally {
            agencies.active(READ_ONLY);
        }
    }

    @Test
    void une_piece_vue_sur_place_est_recue_signee_et_tracee() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");

        call(ORG, put(seenUrl(buyer.getId(), "ID_CARD")), amine)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(1))
                .andExpect(jsonPath("$.pieces[0].source").value("SEEN_ON_SITE"));

        JsonNode id = piece(pieces(admin, buyer), "ID_CARD");
        assertThat(id.get("received").asBoolean()).isTrue();
        assertThat(id.get("seenOnSite").asBoolean()).isTrue();
        assertThat(id.get("seenBy").asText()).isNotBlank();
        assertThat(id.get("seenAt").asText()).isNotBlank();
        assertThat(id.get("documents")).isEmpty();
        List<ActivityEntity> lines = lines(buyer.getId(), ActivityType.PIECE_SEEN_ON_SITE);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).getContent())
                .contains("Pièce d'identité (CIN)", "vue sur place", id.get("seenBy").asText());
        assertThat(lines.get(0).getMetadata()).containsEntry("pieceCode", "ID_CARD");

        // Rejouée : une seule mention, une seule ligne dans l'historique.
        call(ORG, put(seenUrl(buyer.getId(), "ID_CARD")), amine).andExpect(status().isOk());
        assertThat(mentions(buyer.getId())).isEqualTo(1);
        assertThat(lines(buyer.getId(), ActivityType.PIECE_SEEN_ON_SITE)).hasSize(1);

        // Un document qui rejoint la pièce passe devant la mention, sans l'effacer.
        upload(ORG, amine, buyer.getId(), "ID_CARD");
        JsonNode both = piece(pieces(amine, buyer), "ID_CARD");
        assertThat(both.get("source").asText()).isEqualTo("DOCUMENT");
        assertThat(both.get("seenOnSite").asBoolean()).isTrue();
    }

    @Test
    void retirer_la_mention_rend_la_piece_attendue_et_laisse_une_ligne() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        call(ORG, put(seenUrl(buyer.getId(), "BANK_AGREEMENT")), amine).andExpect(status().isOk());

        call(ORG, delete(seenUrl(buyer.getId(), "BANK_AGREEMENT")), amine)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(0));
        JsonNode bank = piece(pieces(amine, buyer), "BANK_AGREEMENT");
        assertThat(bank.get("received").asBoolean()).isFalse();
        assertThat(bank.get("seenOnSite").asBoolean()).isFalse();
        List<ActivityEntity> lines = lines(buyer.getId(), ActivityType.PIECE_SEEN_REMOVED);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).getContent()).contains("Accord de principe de la banque");

        // Rejouée : plus rien à retirer, pas de seconde ligne.
        call(ORG, delete(seenUrl(buyer.getId(), "BANK_AGREEMENT")), amine)
                .andExpect(status().isOk());
        assertThat(lines(buyer.getId(), ActivityType.PIECE_SEEN_REMOVED)).hasSize(1);
    }

    /** R-CRM-14 : les pièces informent, elles ne conditionnent aucun passage d'étape. */
    @Test
    void une_piece_manquante_ne_bloque_aucun_passage() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        assertThat(pieces(amine, buyer).get("received").asInt()).isZero();

        call(
                        ORG,
                        json(
                                patch("/api/v1/dossiers/" + buyer.getId() + "/status"),
                                Map.of("status", "QUALIFYING", "reason", "premier échange")),
                        amine)
                .andExpect(status().isOk());

        fresh();
        assertThat(dossiers.findById(buyer.getId()).orElseThrow().getStatusCode())
                .isEqualTo("CRM_QUALIFYING");
        assertThat(pieces(amine, buyer).get("received").asInt()).isZero();
    }

    @Test
    void une_piece_inconnue_du_type_ne_se_declare_pas() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        call(ORG, put(seenUrl(buyer.getId(), "LAND_TITLE")), amine)
                .andExpect(status().isBadRequest());
        call(ORG, put(seenUrl(buyer.getId(), "INCONNUE")), amine)
                .andExpect(status().isBadRequest());
        assertThat(mentions(buyer.getId())).isZero();
        assertThat(lines(buyer.getId(), ActivityType.PIECE_SEEN_ON_SITE)).isEmpty();
    }

    @Test
    void un_proprietaire_n_a_pas_acces_aux_pieces() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        RequestPostProcessor owner = asUser(ORG, "owner-1", "OWNER");
        call(ORG, get(url(buyer.getId())), owner).andExpect(status().isForbidden());
        call(ORG, put(seenUrl(buyer.getId(), "ID_CARD")), owner).andExpect(status().isForbidden());
        call(ORG, delete(seenUrl(buyer.getId(), "ID_CARD")), owner)
                .andExpect(status().isForbidden());
        assertThat(mentions(buyer.getId())).isZero();
    }

    @Test
    void le_dossier_d_une_autre_agence_est_introuvable() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        call(ORG, put(seenUrl(buyer.getId(), "ID_CARD")), amine).andExpect(status().isOk());
        RequestPostProcessor stranger = asUser(OTHER, "admin-autre", "ADMIN");

        call(OTHER, get(url(buyer.getId())), stranger).andExpect(status().isNotFound());
        call(OTHER, put(seenUrl(buyer.getId(), "BANK_AGREEMENT")), stranger)
                .andExpect(status().isNotFound());
        call(OTHER, delete(seenUrl(buyer.getId(), "ID_CARD")), stranger)
                .andExpect(status().isNotFound());
        assertThat(mentions(buyer.getId())).isEqualTo(1);
    }

    @Test
    void un_agent_borne_a_ses_dossiers_ne_touche_pas_les_pieces_d_un_collegue() throws Exception {
        Dossier mine = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        Dossier hers = dossier(ORG, "CRM_LEAD_BUY", "agent-salma");
        call(ORG, put(seenUrl(hers.getId(), "ID_CARD")), salma).andExpect(status().isOk());
        restrict(true);
        try {
            call(ORG, get(url(hers.getId())), amine).andExpect(status().isNotFound());
            call(ORG, put(seenUrl(hers.getId(), "BANK_AGREEMENT")), amine)
                    .andExpect(status().isNotFound());
            call(ORG, delete(seenUrl(hers.getId(), "ID_CARD")), amine)
                    .andExpect(status().isNotFound());
            call(ORG, put(seenUrl(mine.getId(), "ID_CARD")), amine).andExpect(status().isOk());
        } finally {
            restrict(false);
        }
        assertThat(mentions(hers.getId())).isEqualTo(1);
        assertThat(mentions(mine.getId())).isEqualTo(1);
    }

    @Test
    void le_mandat_signe_sur_atlas_coche_sa_piece_tout_seul() throws Exception {
        Dossier seller = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        Dossier pending = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        Dossier paper = dossier(ORG, "CRM_MANDATE_RENT", "agent-amine");
        Dossier declared = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        Dossier halfSigned = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        LocalDateTime twoDaysAgo = LocalDateTime.now().minusDays(2);
        mandate(seller.getId(), twoDaysAgo, twoDaysAgo);
        mandate(pending.getId(), null, null);
        // Signature sur papier déclarée par l'agence : le mandat porte une date, sans document
        // signé
        // en ligne. Dossier passé à « Mandat signé » alors qu'une seule partie a signé : pareil.
        mandate(declared.getId(), twoDaysAgo, null);
        onlineDocument(mandate(halfSigned.getId(), twoDaysAgo, null), null);

        JsonNode signed = piece(pieces(amine, seller), "SIGNED_MANDATE");
        assertThat(signed.get("received").asBoolean()).isTrue();
        assertThat(signed.get("source").asText()).isEqualTo("SIGNED_ON_ATLAS");
        assertThat(signed.get("signedAt").asText()).isNotBlank();
        assertThat(pieces(amine, seller).get("received").asInt()).isEqualTo(1);
        // Les autres pièces du bien restent à réunir.
        assertThat(piece(pieces(amine, seller), "LAND_TITLE").get("received").asBoolean())
                .isFalse();

        // Mandat en attente de signature, mandat papier : la pièce reste attendue.
        assertThat(piece(pieces(amine, pending), "SIGNED_MANDATE").get("received").asBoolean())
                .isFalse();
        // R-CRM-15 : une date de signature sans signature en ligne terminée ne prouve rien.
        for (Dossier unproven : List.of(declared, halfSigned)) {
            JsonNode mandatePiece = piece(pieces(amine, unproven), "SIGNED_MANDATE");
            assertThat(mandatePiece.get("received").asBoolean()).isFalse();
            assertThat(mandatePiece.get("signedAt").isNull()).isTrue();
            assertThat(pieces(amine, unproven).get("received").asInt()).isZero();
        }
        JsonNode progress =
                summaries(amine, List.of(seller.getId(), declared.getId(), halfSigned.getId()));
        assertThat(progress.get(0).at("/pieces/received").asInt()).isEqualTo(1);
        assertThat(progress.get(1).at("/pieces/received").asInt()).isZero();
        assertThat(progress.get(2).at("/pieces/received").asInt()).isZero();
        assertThat(piece(pieces(amine, paper), "SIGNED_MANDATE").get("received").asBoolean())
                .isFalse();
        // Le mandat papier se justifie par son scan.
        upload(ORG, amine, paper.getId(), "SIGNED_MANDATE");
        assertThat(piece(pieces(amine, paper), "SIGNED_MANDATE").get("source").asText())
                .isEqualTo("DOCUMENT");
    }

    @Test
    void le_resume_de_la_liste_porte_l_avancement_des_pieces() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        Dossier seller = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        Dossier prospect = dossier(ORG, "CRM_LEAD", "agent-amine");
        upload(ORG, amine, buyer.getId(), "ID_CARD");
        upload(ORG, amine, buyer.getId(), "ID_CARD");
        call(ORG, put(seenUrl(buyer.getId(), "BANK_AGREEMENT")), amine).andExpect(status().isOk());
        // Un document sans pièce ne compte pour aucune.
        upload(ORG, amine, buyer.getId(), null);
        mandate(seller.getId(), LocalDateTime.now(), LocalDateTime.now());

        JsonNode list = summaries(amine, List.of(buyer.getId(), seller.getId(), prospect.getId()));
        assertThat(list.get(0).at("/pieces/received").asInt()).isEqualTo(2);
        assertThat(list.get(0).at("/pieces/total").asInt()).isEqualTo(3);
        assertThat(list.get(1).at("/pieces/received").asInt()).isEqualTo(1);
        assertThat(list.get(1).at("/pieces/total").asInt()).isEqualTo(5);
        assertThat(list.get(2).get("pieces").isNull()).isTrue();
    }

    @Test
    void le_resume_lit_les_pieces_en_un_nombre_constant_de_requetes() throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            Dossier d =
                    dossier(ORG, i % 2 == 0 ? "CRM_LEAD_BUY" : "CRM_MANDATE_SALE", "agent-amine");
            upload(ORG, amine, d.getId(), i % 2 == 0 ? "ID_CARD" : "LAND_TITLE");
            call(ORG, put(seenUrl(d.getId(), i % 2 == 0 ? "BANK_AGREEMENT" : "OWNER_ID")), amine)
                    .andExpect(status().isOk());
            ids.add(d.getId());
        }
        // Un premier appel met en cache ce qui se lit une fois par agence (réglages, droits).
        summaries(amine, ids.subList(0, 2));
        long two = statements(ids.subList(0, 2));
        long eight = statements(ids);

        assertThat(eight).isEqualTo(two);
    }

    /**
     * Requêtes de l'appel. Le compteur est celui de tout le serveur : une tâche de fond (relance
     * des webhooks, notifications) qui passe pendant la mesure s'y ajoute. Elle ne peut qu'ajouter,
     * jamais retrancher : la plus petite de trois mesures est celle de l'appel seul.
     */
    private long statements(List<Long> ids) throws Exception {
        long least = Long.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            least = Math.min(least, statementsOnce(ids));
        }
        return least;
    }

    private long statementsOnce(List<Long> ids) throws Exception {
        fresh();
        Statistics stats = em.unwrap(Session.class).getSessionFactory().getStatistics();
        stats.setStatisticsEnabled(true);
        stats.clear();
        assertThat(summaries(amine, ids)).hasSize(ids.size());
        return stats.getPrepareStatementCount();
    }

    private JsonNode summaries(RequestPostProcessor user, List<Long> ids) throws Exception {
        String joined = String.join(",", ids.stream().map(String::valueOf).toList());
        return json(
                call(ORG, get("/api/v1/dossiers/summaries").param("ids", joined), user)
                        .andExpect(status().isOk()));
    }

    private static String url(long id) {
        return "/api/v1/dossiers/" + id + "/pieces";
    }

    private static String seenUrl(long id, String code) {
        return url(id) + "/" + code + "/seen";
    }

    private JsonNode pieces(RequestPostProcessor user, Dossier dossier) throws Exception {
        return json(call(ORG, get(url(dossier.getId())), user).andExpect(status().isOk()));
    }

    private static JsonNode piece(JsonNode pieces, String code) {
        for (JsonNode p : pieces.get("pieces")) {
            if (code.equals(p.get("code").asText())) {
                return p;
            }
        }
        throw new AssertionError("Pièce absente : " + code);
    }

    private static List<String> codes(JsonNode pieces) {
        List<String> codes = new ArrayList<>();
        pieces.get("pieces").forEach(p -> codes.add(p.get("code").asText()));
        return codes;
    }

    private static MockMultipartFile pdf() {
        return new MockMultipartFile(
                "file", "cin.pdf", "application/pdf", "%PDF-1.4 cin".getBytes());
    }

    /** Dépose un document dans le dossier, rattaché ou non à une pièce ; renvoie son id. */
    private long upload(String org, RequestPostProcessor user, long dossierId, String pieceCode)
            throws Exception {
        fresh();
        var request =
                multipart("/api/v1/documents/upload")
                        .file(pdf())
                        .param("dossierId", String.valueOf(dossierId));
        if (pieceCode != null) {
            request.param("pieceCode", pieceCode);
        }
        return json(mockMvc.perform(request.header(TENANT_HEADER, org).with(user))
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private ResultActions attach(
            String org, RequestPostProcessor user, long documentId, String pieceCode)
            throws Exception {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("pieceCode", pieceCode);
        return call(org, json(patch("/api/v1/documents/" + documentId + "/piece"), body), user);
    }

    /** Dossier à la première étape du workflow de son type. */
    private Dossier dossier(String org, String caseType, String agent) {
        DossierWorkflow workflow =
                DossierWorkflowCatalog.systemWorkflow(
                                DossierStatusCodes.effectiveCaseType(caseType))
                        .orElseThrow();
        String code = workflow.initialState();
        Dossier d =
                data.dossierBuilder()
                        .withOrgId(org)
                        .withLeadName("Client " + caseType)
                        .withCaseType(caseType)
                        .withStatus(
                                DossierStatusCodes.project(code, workflow.state(code).orElse(null)))
                        .persist();
        d.setStatusCode(code);
        d.setAssignedTo(agent);
        return dossiers.save(d);
    }

    /**
     * Mandat du dossier ; {@code signedAt} absent tant qu'il attend sa signature. {@code
     * signedOnline} : date à laquelle les deux parties ont fini de signer le document sur Atlas,
     * absente pour une signature sur papier.
     */
    private MandateEntity mandate(
            Long dossierId, LocalDateTime signedAt, LocalDateTime signedOnline) {
        LocalDateTime now = LocalDateTime.now();
        MandateEntity m = new MandateEntity();
        m.setOwnerOrgId("ORG-PIECES-OWNER");
        m.setAgencyOrgId(ORG);
        m.setPropertyId(property().getId());
        m.setRequestId(dossierId);
        m.setProposalId(dossierId);
        m.setMandateType("EXCLUSIVE");
        m.setDurationMonths(3);
        m.setCommissionKind("PERCENT");
        m.setCommissionValue(new BigDecimal("2.5"));
        m.setCommissionPayer("SELLER");
        m.setStatus(
                signedAt == null
                        ? MandateEntity.MANDATE_PENDING_SIGNATURE
                        : MandateEntity.MANDATE_ACTIVE);
        m.setStartsAt(now);
        m.setEndsAt(now.plusMonths(3));
        m.setSignedAt(signedAt);
        m.setDossierId(dossierId);
        m.setCreatedAt(now);
        m.setUpdatedAt(now);
        MandateEntity saved = mandates.saveAndFlush(m);
        if (signedOnline != null) {
            onlineDocument(saved, signedOnline);
        }
        return saved;
    }

    /**
     * Document du mandat à signer en ligne ; {@code completedAt} absent tant qu'il manque une
     * partie.
     */
    private void onlineDocument(MandateEntity mandate, LocalDateTime completedAt) {
        MandateDocumentEntity d = new MandateDocumentEntity();
        d.setMandateId(mandate.getId());
        d.setTemplateVersion("test");
        d.setTemplateValidated(true);
        d.setContentHtml("<p>Mandat</p>");
        d.setContentSha256("0".repeat(64));
        d.setCreatedAt(LocalDateTime.now());
        d.setCompletedAt(completedAt);
        mandateDocuments.saveAndFlush(d);
    }

    private PropertyEntity property() {
        PropertyEntity villa = new PropertyEntity();
        villa.setOrgId("ORG-PIECES-OWNER");
        villa.setTitle("Villa Cap Spartel");
        villa.setPropertyType("HOUSE");
        villa.setTransactionType("SALE");
        villa.setCity("Tanger");
        villa.setSurface(310.0);
        villa.setExpectedPrice(new BigDecimal("8900000"));
        villa.setCurrency("MAD");
        return properties.saveAndFlush(villa);
    }

    private long documents(long dossierId) {
        fresh();
        return ((Number)
                        em.createNativeQuery("SELECT COUNT(*) FROM document WHERE dossier_id = :id")
                                .setParameter("id", dossierId)
                                .getSingleResult())
                .longValue();
    }

    private long mentions(long dossierId) {
        fresh();
        return ((Number)
                        em.createNativeQuery(
                                        "SELECT COUNT(*) FROM dossier_piece_seen"
                                                + " WHERE dossier_id = :id")
                                .setParameter("id", dossierId)
                                .getSingleResult())
                .longValue();
    }

    private List<ActivityEntity> lines(long id, ActivityType type) {
        fresh();
        return em.createQuery(
                        "SELECT a FROM ActivityEntity a WHERE a.dossier.id = :id AND a.type = :type",
                        ActivityEntity.class)
                .setParameter("id", id)
                .setParameter("type", type)
                .getResultList();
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
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions call(
            String org, MockHttpServletRequestBuilder b, RequestPostProcessor user)
            throws Exception {
        fresh();
        return mockMvc.perform(b.header(TENANT_HEADER, org).with(user));
    }
}
