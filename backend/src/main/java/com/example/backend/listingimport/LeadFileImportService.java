package com.example.backend.listingimport;

import com.example.backend.dto.DossierCreateRequest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.ImportJobEntity;
import com.example.backend.entity.enums.DossierSource;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.listingimport.ListingImportResult.RowMessage;
import com.example.backend.owner.PhoneNumbers;
import com.example.backend.people.LeadRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.DossierService;
import com.example.backend.util.TenantContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Import de leads depuis Excel ou CSV, sur le parcours de l'import d'annonces (SF-31, EX-QDD-001 à
 * 005) : lecture et correspondance des colonnes proposée, simulation qui n'écrit rien, puis import
 * qui relit le fichier et refait tous les contrôles. Une ligne devient un dossier ; une personne
 * déjà suivie par un dossier ouvert de l'agence (même téléphone, sous n'importe quelle écriture, ou
 * même e-mail : R-QDD-02 et 03) est complétée, ignorée ou remplacée selon le choix de l'agent. Une
 * cellule vide n'efface jamais une valeur. Aucun consentement n'est créé (R-QDD-08), aucun message
 * n'est envoyé.
 */
@Service
public class LeadFileImportService {

    static final String KIND = "LEADS";
    private static final List<DossierStatus> CLOSED =
            List.of(DossierStatus.WON, DossierStatus.LOST);

    private final DossierService dossierService;
    private final DossierRepository dossiers;
    private final LeadRepository leads;
    private final ImportJobs jobs;

    public LeadFileImportService(
            DossierService dossierService,
            DossierRepository dossiers,
            LeadRepository leads,
            ImportJobs jobs) {
        this.dossierService = dossierService;
        this.dossiers = dossiers;
        this.leads = leads;
        this.jobs = jobs;
    }

    public ListingImportPreview preview(String filename, byte[] bytes, String sheet) {
        ImportTable table = ImportFileReader.read(filename, bytes, sheet);
        List<ListingImportPreview.Field> fields =
                Stream.of(LeadImportField.values())
                        .map(
                                f ->
                                        new ListingImportPreview.Field(
                                                f.name(), f.label(), f == LeadImportField.PHONE))
                        .toList();
        return ListingImportPreview.of(
                filename,
                table,
                h -> {
                    LeadImportField f = LeadImportField.suggest(h);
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
            DuplicateMode duplicates) {
        return run(filename, bytes, sheet, mapping, duplicates, false, null);
    }

    @Transactional
    public ImportReport importLeads(
            String filename,
            byte[] bytes,
            String sheet,
            Map<String, Integer> mapping,
            DuplicateMode duplicates,
            Map<Integer, ImportOutcome> expected) {
        return run(filename, bytes, sheet, mapping, duplicates, true, expected);
    }

    private record Person(String name, String phone, String email, String origin, String notes) {}

    private ImportReport run(
            String filename,
            byte[] bytes,
            String sheet,
            Map<String, Integer> mapping,
            DuplicateMode duplicates,
            boolean apply,
            Map<Integer, ImportOutcome> expected) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        ImportTable table = ImportFileReader.read(filename, bytes, sheet);
        Map<LeadImportField, Integer> map = check(mapping, table.headers().size());
        ImportRun run = new ImportRun(KIND, filename, table, apply, duplicates);
        ImportJobEntity job = apply ? jobs.start(orgId, KIND, filename, table.sheet()) : null;

        // Même personne plus haut dans le fichier : téléphone (forme internationale) ou e-mail →
        // ligne qui l'a apportée.
        Map<String, Integer> seen = new HashMap<>();
        for (int i = 0; i < table.rows().size(); i++) {
            List<String> row = table.rows().get(i);
            if (ImportFileReader.isBlank(row)) {
                continue;
            }
            int line = table.firstDataRow() + i;
            int before = run.errors.size();
            Person p = parse(row, line, map, run);
            if (run.errors.size() > before) {
                run.refuse(line, before);
                continue;
            }
            List<String> keys = keys(p);
            Integer first =
                    keys.stream().map(seen::get).filter(v -> v != null).findFirst().orElse(null);
            if (first != null) {
                run.line(
                        line,
                        ImportOutcome.IGNORED,
                        run.notes(line, "Même personne qu'à la ligne " + first + "."));
                continue;
            }
            keys.forEach(k -> seen.put(k, line));

            Dossier existing = openDossier(orgId, p);
            if (existing == null) {
                if (apply) {
                    create(p, job);
                }
                run.line(line, ImportOutcome.CREATED, run.notes(line, "Nouveau dossier."));
                continue;
            }
            String ref = "Dossier n° " + existing.getId();
            if (run.duplicates == DuplicateMode.IGNORE) {
                run.line(
                        line,
                        ImportOutcome.IGNORED,
                        run.notes(line, ref + " déjà ouvert pour cette personne : ignorée."));
                continue;
            }
            Map<String, String> changes = changes(existing, p, run.duplicates);
            if (changes.isEmpty()) {
                run.line(line, ImportOutcome.IGNORED, run.notes(line, ref + " : déjà à jour."));
                continue;
            }
            if (apply) {
                update(existing, p, changes);
            }
            String verb = run.duplicates == DuplicateMode.REPLACE ? "remplacé" : "ajouté";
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
        return run.report(expected, null, null, job == null ? null : job.getId());
    }

    private Person parse(
            List<String> row, int line, Map<LeadImportField, Integer> map, ImportRun run) {
        String first = ImportTable.cell(row, map.get(LeadImportField.FIRST_NAME));
        String last = ImportTable.cell(row, map.get(LeadImportField.LAST_NAME));
        String name = ImportTable.cell(row, map.get(LeadImportField.NAME));
        if (name == null) {
            name = Stream.of(first, last).filter(v -> v != null).collect(Collectors.joining(" "));
            if (name.isBlank()) {
                name = null;
            }
        }
        String phone = ImportTable.cell(row, map.get(LeadImportField.PHONE));
        String email = ImportTable.cell(row, map.get(LeadImportField.EMAIL));
        String origin = ImportTable.cell(row, map.get(LeadImportField.ORIGIN));
        String notes = ImportTable.cell(row, map.get(LeadImportField.NOTES));
        if (name == null) {
            run.errors.add(new RowMessage(line, LeadImportField.NAME.label(), "Le nom manque."));
        }
        if (phone == null) {
            run.errors.add(
                    new RowMessage(line, LeadImportField.PHONE.label(), "Le téléphone manque."));
        }
        if (email != null && !ListingImportValues.email(email)) {
            run.errors.add(
                    new RowMessage(
                            line,
                            LeadImportField.EMAIL.label(),
                            "« " + email + " » n'est pas une adresse e-mail."));
        }
        fits(name, 255, LeadImportField.NAME, line, run);
        fits(phone, 50, LeadImportField.PHONE, line, run);
        fits(email, 255, LeadImportField.EMAIL, line, run);
        fits(origin, 100, LeadImportField.ORIGIN, line, run);
        fits(notes, 10000, LeadImportField.NOTES, line, run);
        if (phone != null && !PhoneNumbers.isReadable(phone)) {
            run.warnings.add(
                    new RowMessage(
                            line,
                            LeadImportField.PHONE.label(),
                            "Numéro non reconnu, gardé tel quel : à vérifier."));
        }
        return new Person(
                name,
                phone == null ? null : PhoneNumbers.canonical(phone),
                email == null ? null : email.strip(),
                origin,
                notes);
    }

    private static void fits(String v, int max, LeadImportField f, int line, ImportRun run) {
        if (v != null && v.length() > max) {
            run.errors.add(new RowMessage(line, f.label(), max + " caractères au plus."));
        }
    }

    static List<String> keys(Person p) {
        List<String> keys = new ArrayList<>();
        if (p.phone() != null) {
            keys.add("p:" + p.phone().replaceAll("[\\s.\\-()]", ""));
        }
        if (p.email() != null) {
            keys.add("e:" + p.email().toLowerCase(Locale.ROOT));
        }
        return keys;
    }

    /** Le dossier ouvert le plus ancien de la même personne : téléphone d'abord, puis e-mail. */
    private Dossier openDossier(String orgId, Person p) {
        List<Dossier> found =
                p.phone() == null
                        ? List.of()
                        : dossiers.findByLeadPhoneAndOrgIdAndStatusNotIn(p.phone(), orgId, CLOSED);
        if (found.isEmpty() && p.email() != null) {
            found = dossiers.findByLeadEmailAndOrgIdAndStatusNotIn(p.email(), orgId, CLOSED);
        }
        return found.stream().min(Comparator.comparing(Dossier::getId)).orElse(null);
    }

    /** Champ (libellé) → valeur du fichier à écrire, selon le choix de l'agent. */
    private static Map<String, String> changes(Dossier d, Person p, DuplicateMode mode) {
        Map<String, String> out = new LinkedHashMap<>();
        consider(out, "nom", d.getLeadName(), p.name(), mode);
        consider(out, "e-mail", d.getLeadEmail(), p.email(), mode);
        consider(out, "origine", d.getLeadSource(), p.origin(), mode);
        consider(out, "notes", d.getNotes(), p.notes(), mode);
        return out;
    }

    private static void consider(
            Map<String, String> out, String label, String current, String file, DuplicateMode m) {
        if (file == null) {
            return; // une cellule vide n'efface jamais une valeur (EX-QDD-003)
        }
        boolean empty = current == null || current.isBlank();
        if (empty || (m == DuplicateMode.REPLACE && !file.equals(current))) {
            out.put(label, file);
        }
    }

    private void create(Person p, ImportJobEntity job) {
        DossierCreateRequest request = new DossierCreateRequest();
        request.setLeadName(p.name());
        request.setLeadPhone(p.phone());
        request.setLeadEmail(p.email());
        request.setLeadSource(p.origin() == null ? "Import" : p.origin());
        request.setSource(DossierSource.UNKNOWN);
        request.setNotes(p.notes());
        Long id = dossierService.create(request).getId();
        dossiers.findById(id)
                .map(Dossier::getLeadId)
                .flatMap(leads::findById)
                .ifPresent(
                        lead -> {
                            lead.setImportJobId(job.getId());
                            leads.save(lead);
                        });
    }

    private void update(Dossier d, Person p, Map<String, String> changes) {
        boolean identity = false;
        if (changes.containsKey("nom")) {
            d.setLeadName(changes.get("nom"));
            identity = true;
        }
        if (changes.containsKey("e-mail")) {
            d.setLeadEmail(changes.get("e-mail"));
            identity = true;
        }
        if (changes.containsKey("origine")) {
            d.setLeadSource(changes.get("origine"));
        }
        if (changes.containsKey("notes")) {
            d.setNotes(changes.get("notes"));
        }
        d.setUpdatedAt(java.time.LocalDateTime.now());
        dossiers.save(d);
        if (identity) {
            dossierService.identityChanged(d);
        }
    }

    private static Map<LeadImportField, Integer> check(Map<String, Integer> mapping, int width) {
        Map<LeadImportField, Integer> map = new EnumMap<>(LeadImportField.class);
        Map<Integer, LeadImportField> byColumn = new HashMap<>();
        if (mapping != null) {
            mapping.forEach(
                    (field, column) -> {
                        LeadImportField f;
                        try {
                            f = LeadImportField.valueOf(field);
                        } catch (IllegalArgumentException e) {
                            throw new IllegalArgumentException(
                                    "Champ inconnu : "
                                            + (field.length() > 40
                                                    ? field.substring(0, 40)
                                                    : field));
                        }
                        if (column == null) return;
                        if (column < 0 || column >= width) {
                            throw new IllegalArgumentException(
                                    "Colonne inexistante pour « " + f.label() + " ».");
                        }
                        LeadImportField other = byColumn.put(column, f);
                        if (other != null) {
                            throw new IllegalArgumentException(
                                    "Une même colonne ne peut pas remplir « "
                                            + other.label()
                                            + " » et « "
                                            + f.label()
                                            + " ».");
                        }
                        map.put(f, column);
                    });
        }
        if (!map.containsKey(LeadImportField.NAME)
                && !map.containsKey(LeadImportField.LAST_NAME)
                && !map.containsKey(LeadImportField.FIRST_NAME)) {
            throw new IllegalArgumentException("Associez une colonne au nom.");
        }
        if (!map.containsKey(LeadImportField.PHONE)) {
            throw new IllegalArgumentException("Associez une colonne au téléphone.");
        }
        return map;
    }
}
