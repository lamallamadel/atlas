package com.example.backend.listingimport;

import com.example.backend.entity.ImportJobEntity;
import com.example.backend.listingimport.ListingImportResult.RowMessage;
import com.example.backend.people.SocieteEntity;
import com.example.backend.people.SocieteRepository;
import com.example.backend.util.TenantContext;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Import de sociétés (SF-03, EX-CRM-040), sur le parcours des autres imports : aperçu, simulation
 * qui n'écrit rien, import. Une société déjà connue (même ICE, sinon même nom) est complétée par
 * défaut, ignorée ou remplacée au choix de l'agent, pour le fichier ou ligne par ligne.
 */
@Service
public class CompanyImportService {

    static final String KIND = "COMPANIES";

    private final SocieteRepository companies;
    private final ImportJobs jobs;
    private final GuidedImport guided;

    public CompanyImportService(SocieteRepository companies, ImportJobs jobs, GuidedImport guided) {
        this.companies = companies;
        this.jobs = jobs;
        this.guided = guided;
    }

    public ListingImportPreview preview(String filename, byte[] bytes, String sheet) {
        ImportTable table = ImportFileReader.read(filename, bytes, sheet);
        List<ListingImportPreview.Field> fields =
                Stream.of(CompanyImportField.values())
                        .map(
                                f ->
                                        new ListingImportPreview.Field(
                                                f.name(), f.label(), f == CompanyImportField.NAME))
                        .toList();
        return ListingImportPreview.of(
                filename,
                table,
                h -> {
                    CompanyImportField f = CompanyImportField.suggest(h);
                    return f == null ? null : f.name();
                },
                fields);
    }

    @Transactional(readOnly = true)
    public ImportReport simulate(
            String filename,
            byte[] bytes,
            String sheet,
            Map<String, Integer> mapping,
            GuidedImport.Choices choices) {
        return run(filename, bytes, sheet, mapping, choices, false);
    }

    @Transactional
    public ImportReport importCompanies(
            String filename,
            byte[] bytes,
            String sheet,
            Map<String, Integer> mapping,
            GuidedImport.Choices choices) {
        return run(filename, bytes, sheet, mapping, choices, true);
    }

    private record Row(String name, String ice, String rc) {}

    private ImportReport run(
            String filename,
            byte[] bytes,
            String sheet,
            Map<String, Integer> mapping,
            GuidedImport.Choices choices,
            boolean apply) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        ImportTable table =
                ImportFileReader.read(filename, bytes, sheet).corrected(choices.corrections());
        Map<CompanyImportField, Integer> map = check(mapping, table.headers().size());
        ImportRun run = new ImportRun(KIND, filename, table, apply, choices.duplicates());
        run.rowModes = choices.rowModes();
        ImportJobEntity job = apply ? jobs.start(orgId, KIND, filename, table.sheet()) : null;
        Map<String, Integer> inFile = new HashMap<>();

        for (int i = 0; i < table.rows().size(); i++) {
            List<String> cells = table.rows().get(i);
            if (ImportFileReader.isBlank(cells)) {
                continue;
            }
            int line = table.firstDataRow() + i;
            int before = run.errors.size();
            Row r = parse(cells, line, map, run);
            if (run.errors.size() > before) {
                run.refuse(line, before);
                continue;
            }
            List<String> keys =
                    Stream.of(
                                    r.ice() == null ? null : "i:" + r.ice(),
                                    "n:" + ListingImportField.normalize(r.name()))
                            .filter(k -> k != null)
                            .toList();
            Integer first =
                    keys.stream().map(inFile::get).filter(v -> v != null).findFirst().orElse(null);
            if (first != null) {
                run.line(
                        line,
                        ImportOutcome.IGNORED,
                        run.notes(line, "Même société qu'à la ligne " + first + "."));
                continue;
            }
            keys.forEach(k -> inFile.put(k, line));

            SocieteEntity known =
                    r.ice() == null
                            ? null
                            : companies.findFirstByOrgIdAndIce(orgId, r.ice()).orElse(null);
            if (known == null) {
                known = companies.findByName(orgId, r.name()).stream().findFirst().orElse(null);
            }
            DuplicateMode mode = run.modeFor(line);
            if (known != null) {
                run.match(line, "Société « " + known.getName() + " »");
            }
            if (known == null || mode == DuplicateMode.CREATE) {
                if (known != null && r.ice() != null && r.ice().equals(known.getIce())) {
                    // L'ICE est unique dans l'agence : on ne crée pas une deuxième fiche.
                    run.line(
                            line,
                            ImportOutcome.IGNORED,
                            run.notes(
                                    line,
                                    "Société « "
                                            + known.getName()
                                            + " » : même ICE, une seule fiche possible."));
                    continue;
                }
                if (apply) {
                    SocieteEntity s = new SocieteEntity();
                    s.setOrgId(orgId);
                    s.setName(cut(r.name(), 255));
                    s.setIce(r.ice());
                    s.setRcNumber(cut(r.rc(), 40));
                    Long id = companies.save(s).getId();
                    guided.record(job, ImportJobRecordEntity.Type.SOCIETE, id);
                }
                run.line(line, ImportOutcome.CREATED, run.notes(line, "Nouvelle société."));
                continue;
            }
            String ref = "Société déjà connue (" + known.getName() + ")";
            if (mode == DuplicateMode.IGNORE) {
                run.line(line, ImportOutcome.IGNORED, run.notes(line, ref + " : ignorée."));
                continue;
            }
            Map<String, String> changes = new LinkedHashMap<>();
            consider(changes, "ICE", known.getIce(), r.ice(), mode);
            consider(changes, "registre de commerce", known.getRcNumber(), r.rc(), mode);
            Long knownId = known.getId();
            if (changes.containsKey("ICE")
                    && companies
                            .findFirstByOrgIdAndIce(orgId, r.ice())
                            .filter(o -> !o.getId().equals(knownId))
                            .isPresent()) {
                changes.remove("ICE");
                run.warnings.add(
                        new RowMessage(line, "ICE", "Cet ICE est déjà celui d'une autre société."));
            }
            if (changes.isEmpty()) {
                run.line(line, ImportOutcome.IGNORED, run.notes(line, ref + " : déjà à jour."));
                continue;
            }
            if (apply) {
                if (changes.containsKey("ICE")) known.setIce(r.ice());
                if (changes.containsKey("registre de commerce")) {
                    known.setRcNumber(cut(r.rc(), 40));
                }
                companies.save(known);
            }
            String verb = mode == DuplicateMode.REPLACE ? "remplacé" : "ajouté";
            run.line(
                    line,
                    ImportOutcome.COMPLETED,
                    run.notes(
                            line,
                            ref
                                    + " : "
                                    + String.join(", ", changes.keySet())
                                    + " "
                                    + verb
                                    + (changes.size() > 1 ? "s" : "")
                                    + "."));
        }
        if (job != null) {
            jobs.finish(job, run);
        }
        return run.report(choices.expected(), null, null, job == null ? null : job.getId());
    }

    private Row parse(
            List<String> row, int line, Map<CompanyImportField, Integer> map, ImportRun run) {
        String name = ImportTable.cell(row, map.get(CompanyImportField.NAME));
        String ice = ImportTable.cell(row, map.get(CompanyImportField.ICE));
        String rc = ImportTable.cell(row, map.get(CompanyImportField.RC_NUMBER));
        if (name == null) {
            run.errors.add(new RowMessage(line, CompanyImportField.NAME.label(), "Le nom manque."));
        } else if (name.length() > 255) {
            run.errors.add(
                    new RowMessage(
                            line, CompanyImportField.NAME.label(), "255 caractères au plus."));
        }
        if (ice != null) {
            ice = ice.replaceAll("\\s", "");
            if (!ice.matches("\\d{15}")) {
                run.errors.add(
                        new RowMessage(
                                line, CompanyImportField.ICE.label(), "L'ICE compte 15 chiffres."));
            }
        }
        return new Row(name, ice, rc);
    }

    private static void consider(
            Map<String, String> out, String label, String current, String file, DuplicateMode m) {
        if (file == null) {
            return;
        }
        boolean empty = current == null || current.isBlank();
        if (empty || (m == DuplicateMode.REPLACE && !file.equals(current))) {
            out.put(label, file);
        }
    }

    private static Map<CompanyImportField, Integer> check(Map<String, Integer> mapping, int width) {
        Map<CompanyImportField, Integer> map = new EnumMap<>(CompanyImportField.class);
        mapping.forEach(
                (field, column) -> {
                    CompanyImportField f;
                    try {
                        f = CompanyImportField.valueOf(field);
                    } catch (IllegalArgumentException e) {
                        throw new IllegalArgumentException("Champ inconnu : " + cut(field, 40));
                    }
                    if (column == null) return;
                    if (column < 0 || column >= width) {
                        throw new IllegalArgumentException(
                                "Colonne inexistante pour « " + f.label() + " ».");
                    }
                    map.put(f, column);
                });
        if (!map.containsKey(CompanyImportField.NAME)) {
            throw new IllegalArgumentException("Associez une colonne au nom de la société.");
        }
        return map;
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
