package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.service.DataExportService;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Contenu de l'export des données de l'agence (loi 09-08, portabilité) : avant, l'export « terminé
 * » ne contenait que des listes vides. Il contient désormais les données de l'agence, et d'elle
 * seule, sans secret ni contenu chiffré.
 */
@BackendE2ETest
class DataExportContentBackendE2ETest extends BaseBackendE2ETest {

    @Autowired private DataExportService exports;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;

    @Test
    @SuppressWarnings("unchecked")
    void theExportHoldsTheAgencysOwnData_andNoSecret() {
        Annonce annonce =
                testDataBuilder
                        .annonceBuilder()
                        .withOrgId("ORG-EXP-A")
                        .withTitle("Villa export")
                        .persist();
        Dossier mine =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId("ORG-EXP-A")
                        .withAnnonceId(annonce.getId())
                        .withLeadName("Client exporté")
                        .persist();
        testDataBuilder
                .dossierBuilder()
                .withOrgId("ORG-EXP-B")
                .withLeadName("Client d'une autre agence")
                .persist();

        Map<String, Object> data = exports.collect("ORG-EXP-A", true, false);

        List<Map<String, Object>> dossiers = (List<Map<String, Object>>) data.get("dossiers");
        assertThat(dossiers).extracting(d -> d.get("lead_name")).containsExactly("Client exporté");
        assertThat((List<Map<String, Object>>) data.get("annonces"))
                .extracting(a -> a.get("title"))
                .containsExactly("Villa export");
        assertThat(data)
                .containsKeys(
                        "parties",
                        "activities",
                        "messages",
                        "appointments",
                        "tasks",
                        "consents",
                        "documents",
                        "statusHistory");
        assertThat(data).doesNotContainKey("auditLogs");
        String all = data.toString();
        assertThat(all).doesNotContain("Client d'une autre agence");
        for (List<Map<String, Object>> rows :
                data.values().stream()
                        .filter(List.class::isInstance)
                        .map(v -> (List<Map<String, Object>>) v)
                        .toList()) {
            for (Map<String, Object> row : rows) {
                assertThat(row.keySet())
                        .noneMatch(
                                k ->
                                        k.endsWith("_encrypted")
                                                || k.contains("hash")
                                                || k.contains("token"));
            }
        }
        assertThat(mine.getId()).isNotNull();
    }
}
