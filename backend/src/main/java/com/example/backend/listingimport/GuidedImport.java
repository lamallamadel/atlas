package com.example.backend.listingimport;

import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.ImportJobEntity;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.service.ConsentProof;
import com.example.backend.service.ConsentementService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Ce que l'import guidé ajoute aux imports de SF-31 (SF-03, EX-CRM-039 à 046) : le choix de l'agent
 * pour chaque doublon, les cellules corrigées dans l'aperçu, la déclaration d'accord pour tout le
 * fichier, et la liste des fiches créées, pour pouvoir annuler l'import.
 */
@Service
public class GuidedImport {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Accord déclaré pour tout le fichier : son origine, les canaux et l'usage. */
    public record Declaration(
            String origin, List<ConsentementChannel> channels, ConsentementType type) {}

    /** Réglages d'un import guidé, communs à la simulation et à l'import. */
    public record Choices(
            DuplicateMode duplicates,
            Map<Integer, DuplicateMode> rowModes,
            Map<Integer, Map<Integer, String>> corrections,
            Declaration consent,
            Map<Integer, ImportOutcome> expected) {

        static Choices of(DuplicateMode duplicates) {
            return new Choices(duplicates, Map.of(), Map.of(), null, null);
        }

        Choices withExpected(Map<Integer, ImportOutcome> expected) {
            return new Choices(duplicates, rowModes, corrections, consent, expected);
        }
    }

    private final ConsentementRepository consents;
    private final ImportJobRecordRepository records;

    public GuidedImport(ConsentementRepository consents, ImportJobRecordRepository records) {
        this.consents = consents;
        this.records = records;
    }

    /**
     * Lit les réglages envoyés par l'écran. « Remplacer », pour le fichier ou pour une ligne, reste
     * réservé à l'administrateur (Q-QDD-03).
     */
    public static Choices choices(
            String duplicates,
            String rowModes,
            String corrections,
            String consentOrigin,
            String consentChannels,
            String consentType,
            String expected) {
        Map<Integer, DuplicateMode> modes = new HashMap<>();
        for (Map.Entry<String, String> e : read(rowModes, "choix des doublons").entrySet()) {
            modes.put(row(e.getKey()), ListingImportController.duplicates(e.getValue()));
        }
        Map<Integer, Map<Integer, String>> fixes = new HashMap<>();
        if (corrections != null && !corrections.isBlank()) {
            Map<String, Map<String, String>> raw;
            try {
                raw =
                        JSON.readValue(
                                corrections,
                                new TypeReference<Map<String, Map<String, String>>>() {});
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("Corrections illisibles.");
            }
            if (raw != null) {
                raw.forEach(
                        (r, cells) -> {
                            Map<Integer, String> byColumn = new HashMap<>();
                            if (cells != null) {
                                cells.forEach(
                                        (c, v) ->
                                                byColumn.put(
                                                        row(c),
                                                        v == null || v.length() <= 10000
                                                                ? v
                                                                : v.substring(0, 10000)));
                            }
                            fixes.put(row(r), byColumn);
                        });
            }
        }
        return new Choices(
                ListingImportController.duplicates(duplicates),
                modes,
                fixes,
                declaration(consentOrigin, consentChannels, consentType),
                ImportJobs.expectedOf(expected));
    }

    private static Declaration declaration(String origin, String channels, String type) {
        if (origin == null || origin.isBlank()) {
            if ((channels != null && !channels.isBlank()) || (type != null && !type.isBlank())) {
                throw new IllegalArgumentException(
                        "Dites d'où vient l'accord des personnes du fichier.");
            }
            return null; // accord « à recueillir » (R-CRM : défaut)
        }
        if (origin.strip().length() > 255) {
            throw new IllegalArgumentException("Origine de l'accord : 255 caractères au plus.");
        }
        Set<ConsentementChannel> list = new LinkedHashSet<>();
        for (String c : channels == null ? new String[0] : channels.split(",")) {
            if (c.isBlank()) continue;
            try {
                list.add(ConsentementChannel.valueOf(c.strip().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Canal inconnu : " + cut(c.strip(), 20));
            }
        }
        if (list.isEmpty()) {
            throw new IllegalArgumentException("Choisissez au moins un canal pour l'accord.");
        }
        ConsentementType use = ConsentementType.TRANSACTIONNEL;
        if (type != null && !type.isBlank()) {
            use = ConsentementType.valueOf(type.strip().toUpperCase(Locale.ROOT));
            if (use != ConsentementType.TRANSACTIONNEL && use != ConsentementType.MARKETING) {
                throw new IllegalArgumentException(
                        "Usage de l'accord : TRANSACTIONNEL ou MARKETING.");
            }
        }
        return new Declaration(origin.strip(), new ArrayList<>(list), use);
    }

    /**
     * Note l'accord déclaré pour le fichier sur une personne créée par l'import : un accord par
     * canal, avec le texte de la déclaration comme preuve. Aucun message n'est envoyé.
     */
    void declare(Declaration d, Long contactId, String filename, ImportJobEntity job) {
        write(d, contactId, null, filename, job);
    }

    /** Même déclaration, sur un lead qui n'a pas encore de contact. */
    void declareOnLead(Declaration d, Long leadId, String filename, ImportJobEntity job) {
        write(d, null, leadId, filename, job);
    }

    private void write(
            Declaration d, Long contactId, Long leadId, String filename, ImportJobEntity job) {
        if (d == null || (contactId == null && leadId == null) || job == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (ConsentementChannel channel : d.channels()) {
            ConsentementEntity c = new ConsentementEntity();
            c.setOrgId(job.getOrgId());
            c.setContactId(contactId);
            c.setLeadId(leadId);
            c.setChannel(channel);
            c.setConsentType(d.type());
            c.setStatus(ConsentementStatus.GRANTED);
            Map<String, Object> meta = new HashMap<>();
            ConsentementService.stampAgentProof(meta, now);
            meta.put("source", "IMPORT_DECLARATION");
            meta.put("method", "IMPORT_DECLARATION");
            meta.put("origin", d.origin());
            meta.put("importJobId", job.getId());
            ConsentProof.put(
                    meta,
                    ConsentProof.importDeclaration(filename, d.origin(), d.type(), channel),
                    ConsentProof.IMPORT_DECLARATION_V1,
                    ConsentProof.FR);
            c.setMeta(meta);
            c.setCreatedAt(now);
            c.setUpdatedAt(now);
            consents.save(c);
        }
    }

    /** Fiche créée par l'import, à reprendre si on l'annule. */
    void record(ImportJobEntity job, ImportJobRecordEntity.Type type, Long id) {
        if (job != null && id != null) {
            records.save(new ImportJobRecordEntity(job.getOrgId(), job.getId(), type, id));
        }
    }

    private static Map<String, String> read(String json, String what) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, String> raw =
                    JSON.readValue(json, new TypeReference<Map<String, String>>() {});
            return raw == null ? Map.of() : raw;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Illisible : " + what + ".");
        }
    }

    private static int row(String raw) {
        try {
            return Integer.parseInt(raw.strip());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Numéro de ligne illisible : " + cut(raw, 10));
        }
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
