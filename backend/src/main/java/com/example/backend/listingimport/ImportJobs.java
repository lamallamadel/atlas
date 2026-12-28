package com.example.backend.listingimport;

import com.example.backend.entity.ImportJobEntity;
import com.example.backend.entity.enums.ImportJobStatus;
import com.example.backend.repository.ImportJobRepository;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Trace de chaque import réel (SF-31) : fichier, feuille, auteur et quatre compteurs. La simulation
 * n'en laisse aucune. Les personnes créées portent l'identifiant de leur import, d'où leur fiche
 * tire « importé du fichier …, le …, par … » (EX-QDD-032).
 */
@Service
public class ImportJobs {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final ImportJobRepository jobs;

    public ImportJobs(ImportJobRepository jobs) {
        this.jobs = jobs;
    }

    ImportJobEntity start(String orgId, String kind, String filename, String sheet) {
        ImportJobEntity job = new ImportJobEntity();
        job.setOrgId(orgId);
        job.setKind(kind);
        job.setFilename(cut(filename, 255));
        job.setSheetName(cut(sheet, 255));
        job.setStatus(ImportJobStatus.IN_PROGRESS);
        return jobs.save(job);
    }

    void finish(ImportJobEntity job, ImportRun run) {
        job.setTotalRows(run.lines.size());
        job.setCreatedCount(run.count(ImportOutcome.CREATED));
        job.setCompletedCount(run.count(ImportOutcome.COMPLETED));
        job.setSuccessCount(run.count(ImportOutcome.CREATED) + run.count(ImportOutcome.COMPLETED));
        job.setSkippedCount(run.count(ImportOutcome.IGNORED));
        job.setErrorCount(run.count(ImportOutcome.REFUSED));
        StringBuilder report = new StringBuilder();
        for (ImportReport.Line l : run.lines) {
            if (l.outcome() == ImportOutcome.REFUSED || l.outcome() == ImportOutcome.IGNORED) {
                report.append("Ligne ")
                        .append(l.row())
                        .append(" (")
                        .append(l.outcome().label().toLowerCase(java.util.Locale.ROOT))
                        .append(") : ")
                        .append(l.reason())
                        .append('\n');
            }
        }
        job.setErrorReport(report.length() == 0 ? null : report.toString());
        job.setStatus(ImportJobStatus.COMPLETED);
        jobs.save(job);
    }

    /**
     * Sort de chaque ligne annoncé par la simulation, renvoyé par l'écran avec l'import : {@code
     * {"2":"CREATED","3":"COMPLETED"}}. Illisible ou absent : aucune comparaison.
     */
    public static Map<Integer, ImportOutcome> expectedOf(String json) {
        Map<Integer, ImportOutcome> out = new HashMap<>();
        if (json == null || json.isBlank() || json.length() > 200_000) {
            return out;
        }
        try {
            Map<String, String> raw =
                    JSON.readValue(json, new TypeReference<Map<String, String>>() {});
            if (raw != null) {
                raw.forEach(
                        (row, outcome) -> {
                            try {
                                out.put(Integer.valueOf(row), ImportOutcome.valueOf(outcome));
                            } catch (RuntimeException ignored) {
                                // ligne ou sort inconnus : pas de comparaison pour elle
                            }
                        });
            }
        } catch (RuntimeException e) {
            return new HashMap<>();
        }
        return out;
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
