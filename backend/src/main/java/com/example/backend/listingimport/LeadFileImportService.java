package com.example.backend.listingimport;

import com.example.backend.dto.DossierCreateRequest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.ImportJobEntity;
import com.example.backend.entity.enums.DossierSource;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.listingimport.ListingImportResult.RowMessage;
import com.example.backend.owner.PhoneNumbers;
import com.example.backend.people.ContactRepository;
import com.example.backend.people.LeadRepository;
import com.example.backend.people.SocieteRepository;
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
 * cellule vide n'efface jamais une valeur. Import guidé (SF-03, EX-CRM-039 à 044) : le bouton «
 * Dossiers » choisit le type des dossiers créés, les colonnes Société et ICE rattachent la personne
 * à sa société, l'agent décide pour chaque doublon, et le responsable peut déclarer l'accord pour
 * tout le fichier. Sans déclaration, aucun consentement n'est créé (R-QDD-08) ; aucun message n'est
 * envoyé.
 */
@Service
public class LeadFileImportService {

    static final String KIND = "LEADS";
    static final String DOSSIERS = "DOSSIERS";

    /** Types qu'un import de dossiers peut créer (SF-03, EX-CRM-040). */
    public static final List<String> CASE_TYPES =
            List.of("CRM_LEAD_BUY", "CRM_LEAD_RENT", "CRM_MANDATE_SALE", "CRM_MANDATE_RENT");

    private static final List<DossierStatus> CLOSED =
            List.of(DossierStatus.WON, DossierStatus.LOST);

    private final DossierService dossierService;
    private final DossierRepository dossiers;
    private final LeadRepository leads;
    private final ImportJobs jobs;
    private final ContactRepository contacts;
    private final SocieteRepository companies;
    private final GuidedImport guided;

    public LeadFileImportService(
            DossierService dossierService,
            DossierRepository dossiers,
            LeadRepository leads,
            ImportJobs jobs,
            ContactRepository contacts,
            SocieteRepository companies,
            GuidedImport guided) {
        this.dossierService = dossierService;
        this.dossiers = dossiers;
        this.leads = leads;
        this.jobs = jobs;
        this.contacts = contacts;
        this.companies = companies;
        this.guided = guided;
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
            GuidedImport.Choices choices,
            String caseType) {
        return run(filename, bytes, sheet, mapping, choices, caseType, false);
    }

    @Transactional
    public ImportReport importLeads(
            String filename,
            byte[] bytes,
            String sheet,
            Map<String, Integer> mapping,
            GuidedImport.Choices choices,
            String caseType) {
        return run(filename, bytes, sheet, mapping, choices, caseType, true);
    }

    private record Person(
            String name,
            String phone,
            String email,
            String origin,
            String notes,
            String company,
            String companyIce) {}

    private ImportReport run(
            String filename,
            byte[] bytes,
            String sheet,
            Map<String, Integer> mapping,
            GuidedImport.Choices choices,
            String caseType,
            boolean apply) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        if (caseType != null && !CASE_TYPES.contains(caseType)) {
            throw new IllegalArgumentException("Type de dossier inconnu pour un import.");
        }
        String kind = caseType == null ? KIND : DOSSIERS;
        ImportTable table =
                ImportFileReader.read(filename, bytes, sheet).corrected(choices.corrections());
        Map<LeadImportField, Integer> map = check(mapping, table.headers().size());
        ImportRun run = new ImportRun(kind, filename, table, apply, choices.duplicates());
        run.rowModes = choices.rowModes();
        ImportJobEntity job = apply ? jobs.start(orgId, kind, filename, table.sheet()) : null;
        ImportCompanies societes = new ImportCompanies(companies, guided, orgId, run, job);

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
            DuplicateMode mode = run.modeFor(line);
            if (existing != null) {
                run.match(
                        line,
                        "Dossier n° "
                                + existing.getId()
                                + (existing.getLeadName() == null
                                        ? ""
                                        : " (" + existing.getLeadName() + ")"));
            }
            if (existing == null || mode == DuplicateMode.CREATE) {
                ImportCompanies.Pick company = societes.pick(line, p.company(), p.companyIce());
                // Une personne déjà connue garde ses propres choix : la déclaration du fichier ne
                // remplace jamais un accord ou un refus noté.
                GuidedImport.Declaration consent = choices.consent();
                boolean knownPerson =
                        consent != null
                                && !contacts.findMatching(
                                                orgId,
                                                p.phone() == null
                                                        ? List.of("-")
                                                        : com.example.backend.people.PhoneNumbers
                                                                .variants(p.phone()),
                                                p.email() == null ? "-" : p.email())
                                        .isEmpty();
                if (knownPerson) {
                    consent = null;
                }
                if (apply) {
                    create(p, job, caseType, company, consent, filename);
                }
                String note =
                        (existing == null
                                        ? "Nouveau dossier."
                                        : "Nouveau dossier, à votre demande.")
                                + ImportCompanies.note(company)
                                + (consent != null
                                        ? " Accord déclaré pour le fichier."
                                        : knownPerson
                                                ? " Accord non déclaré : la personne est déjà"
                                                        + " connue et garde ses choix."
                                                : "");
                run.line(line, ImportOutcome.CREATED, run.notes(line, note));
                continue;
            }
            String ref = "Dossier n° " + existing.getId();
            if (mode == DuplicateMode.IGNORE) {
                run.line(
                        line,
                        ImportOutcome.IGNORED,
                        run.notes(line, ref + " déjà ouvert pour cette personne : ignorée."));
                continue;
            }
            Map<String, String> changes = changes(existing, p, mode);
            if (changes.isEmpty()) {
                run.line(line, ImportOutcome.IGNORED, run.notes(line, ref + " : déjà à jour."));
                continue;
            }
            if (apply) {
                update(existing, p, changes);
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
        String company = ImportTable.cell(row, map.get(LeadImportField.COMPANY));
        String companyIce = ImportTable.cell(row, map.get(LeadImportField.COMPANY_ICE));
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
                notes,
                company,
                companyIce);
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

    private void create(
            Person p,
            ImportJobEntity job,
            String caseType,
            ImportCompanies.Pick company,
            GuidedImport.Declaration consent,
            String filename) {
        DossierCreateRequest request = new DossierCreateRequest();
        request.setLeadName(p.name());
        request.setLeadPhone(p.phone());
        request.setLeadEmail(p.email());
        request.setLeadSource(p.origin() == null ? "Import" : p.origin());
        request.setSource(DossierSource.UNKNOWN);
        request.setNotes(p.notes());
        request.setCaseType(caseType);
        Long id = dossierService.create(request).getId();
        guided.record(job, ImportJobRecordEntity.Type.DOSSIER, id);
        Dossier dossier = dossiers.findById(id).orElse(null);
        if (dossier == null) {
            return;
        }
        if (dossier.getLeadId() != null) {
            // Un lead n'a pas encore de contact (SF-03, D2) : la société est notée sur le lead et
            // reportée sur le contact à la qualification ; l'accord déclaré va sur le lead.
            leads.findById(dossier.getLeadId())
                    .ifPresent(
                            lead -> {
                                lead.setImportJobId(job.getId());
                                if (company != null && company.id() != null) {
                                    java.util.Map<String, Object> details =
                                            lead.getDetails() == null
                                                    ? new java.util.HashMap<>()
                                                    : new java.util.HashMap<>(lead.getDetails());
                                    details.put("societeId", company.id());
                                    details.put("societe", company.name());
                                    lead.setDetails(details);
                                }
                                leads.save(lead);
                                if (lead.getContactId() == null) {
                                    guided.declareOnLead(consent, lead.getId(), filename, job);
                                }
                            });
        }
        Long contactId = dossier.getContactId();
        if (contactId == null) {
            return;
        }
        contacts.findById(contactId)
                .ifPresent(
                        c -> {
                            // Contact né avec ce dossier (mandat) : il part avec l'import s'il est
                            // annulé, et reçoit l'accord déclaré.
                            if (c.getImportJobId() == null
                                    && c.getCreatedAt() != null
                                    && job.getCreatedAt() != null
                                    && !c.getCreatedAt().isBefore(job.getCreatedAt())) {
                                c.setImportJobId(job.getId());
                                guided.record(job, ImportJobRecordEntity.Type.CONTACT, c.getId());
                                guided.declare(consent, c.getId(), filename, job);
                            }
                            if (company != null && c.getSocieteId() == null) {
                                c.setSocieteId(company.id());
                            }
                            contacts.save(c);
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
