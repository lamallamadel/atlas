package com.example.backend.listingimport;

import com.example.backend.entity.ImportJobEntity;
import com.example.backend.listingimport.ListingImportResult.RowMessage;
import com.example.backend.owner.PhoneNumbers;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.people.SocieteRepository;
import com.example.backend.util.TenantContext;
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
 * Import de contacts sans dossier, avec simulation (SF-31) et import guidé (SF-03, EX-CRM-039 à
 * 044). Une personne déjà connue (même nom, et même téléphone ou même e-mail) est complétée par
 * défaut, ignorée ou remplacée au choix ; un téléphone connu sous un autre nom crée une autre
 * personne, sauf si l'agent décide autrement pour cette ligne. Les colonnes Société et ICE
 * rattachent le contact à sa société, reprise ou créée une seule fois. Un numéro illisible est
 * gardé tel quel et signalé (R-QDD-01). Aucun consentement n'est déduit (R-QDD-08) : le responsable
 * peut le déclarer pour tout le fichier. Aucun message n'est envoyé.
 */
@Service
public class ContactImportService {

    static final String KIND = "CONTACTS";

    private final ContactRepository contacts;
    private final ImportJobs jobs;
    private final SocieteRepository companies;
    private final GuidedImport guided;

    public ContactImportService(
            ContactRepository contacts,
            ImportJobs jobs,
            SocieteRepository companies,
            GuidedImport guided) {
        this.contacts = contacts;
        this.jobs = jobs;
        this.companies = companies;
        this.guided = guided;
    }

    public ListingImportPreview preview(String filename, byte[] bytes, String sheet) {
        ImportTable table = ImportFileReader.read(filename, bytes, sheet);
        List<ListingImportPreview.Field> fields =
                Stream.of(ContactImportField.values())
                        .map(f -> new ListingImportPreview.Field(f.name(), f.label(), false))
                        .toList();
        return ListingImportPreview.of(
                filename,
                table,
                h -> {
                    ContactImportField f = ContactImportField.suggest(h);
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
    public ImportReport importContacts(
            String filename,
            byte[] bytes,
            String sheet,
            Map<String, Integer> mapping,
            GuidedImport.Choices choices) {
        return run(filename, bytes, sheet, mapping, choices, true);
    }

    private record Row(
            String name,
            String first,
            String last,
            String phone,
            String email,
            String address,
            String company,
            String companyIce) {}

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
        Map<ContactImportField, Integer> map = check(mapping, table.headers().size());
        ImportRun run = new ImportRun(KIND, filename, table, apply, choices.duplicates());
        run.rowModes = choices.rowModes();
        ImportJobEntity job = apply ? jobs.start(orgId, KIND, filename, table.sheet()) : null;
        ImportCompanies societes = new ImportCompanies(companies, guided, orgId, run, job);
        // nom|téléphone ou nom|e-mail déjà vus dans le fichier → ligne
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
            String key = ListingImportField.normalize(r.name());
            List<String> keys =
                    Stream.of(
                                    r.phone() == null
                                            ? null
                                            : r.phone().replaceAll("[\\s.\\-()]", ""),
                                    r.email() == null ? null : r.email().toLowerCase(Locale.ROOT))
                            .filter(v -> v != null)
                            .map(v -> key + "|" + v)
                            .toList();
            Integer first =
                    keys.stream().map(inFile::get).filter(v -> v != null).findFirst().orElse(null);
            if (first != null) {
                run.line(
                        line,
                        ImportOutcome.IGNORED,
                        run.notes(line, "Même personne qu'à la ligne " + first + "."));
                continue;
            }
            keys.forEach(k -> inFile.put(k, line));

            List<ContactEntity> sameDetails =
                    contacts
                            .findMatching(
                                    orgId,
                                    r.phone() == null
                                            ? List.of("-")
                                            : com.example.backend.people.PhoneNumbers.variants(
                                                    r.phone()),
                                    r.email() == null ? "-" : r.email())
                            .stream()
                            .filter(c -> !c.isConfidential())
                            .toList();
            ContactEntity known =
                    sameDetails.stream()
                            .filter(
                                    c ->
                                            key.equals(
                                                    ListingImportField.normalize(
                                                            c.getDisplayName())))
                            .findFirst()
                            .orElse(null);
            DuplicateMode mode = run.modeFor(line);
            if (known == null && !sameDetails.isEmpty()) {
                // Mêmes coordonnées sous un autre nom : une autre personne, sauf si l'agent dit
                // pour cette ligne que c'est la même (EX-CRM-041).
                ContactEntity other = sameDetails.get(0);
                run.match(line, "Contact « " + other.getDisplayName() + " » (autre nom)");
                if (run.rowModes.containsKey(line) && mode != DuplicateMode.CREATE) {
                    known = other;
                } else {
                    mode = DuplicateMode.CREATE;
                }
            } else if (known != null) {
                run.match(line, "Contact « " + known.getDisplayName() + " »");
            }
            if (known == null || mode == DuplicateMode.CREATE) {
                if (!sameDetails.isEmpty() && !run.rowModes.containsKey(line)) {
                    run.warnings.add(
                            new RowMessage(
                                    line,
                                    null,
                                    "Téléphone ou e-mail déjà connu sous un autre nom : ajouté"
                                            + " comme une autre personne."));
                }
                ImportCompanies.Pick company = societes.pick(line, r.company(), r.companyIce());
                if (apply) {
                    ContactEntity contact = new ContactEntity();
                    contact.setOrgId(orgId);
                    contact.setDisplayName(cut(r.name(), 255));
                    contact.setFirstName(cut(r.first(), 120));
                    contact.setLastName(cut(r.last(), 120));
                    contact.setPhone(r.phone());
                    contact.setEmail(cut(r.email(), 255));
                    contact.setAddress(cut(r.address(), 500));
                    contact.setSocieteId(company == null ? null : company.id());
                    contact.setImportJobId(job.getId());
                    Long id = contacts.save(contact).getId();
                    guided.record(job, ImportJobRecordEntity.Type.CONTACT, id);
                    guided.declare(choices.consent(), id, filename, job);
                }
                String note =
                        (known == null ? "Nouveau contact." : "Nouveau contact, à votre demande.")
                                + ImportCompanies.note(company)
                                + (choices.consent() == null
                                        ? ""
                                        : " Accord déclaré pour le fichier.");
                run.line(line, ImportOutcome.CREATED, run.notes(line, note));
                continue;
            }
            String ref = "Contact déjà connu (" + known.getDisplayName() + ")";
            if (mode == DuplicateMode.IGNORE) {
                run.line(line, ImportOutcome.IGNORED, run.notes(line, ref + " : ignoré."));
                continue;
            }
            Map<String, String> changes = changes(known, r, mode);
            ImportCompanies.Pick company =
                    known.getSocieteId() == null
                            ? societes.pick(line, r.company(), r.companyIce())
                            : null;
            if (company != null) {
                changes.put("société", company.name());
            }
            if (changes.isEmpty()) {
                run.line(line, ImportOutcome.IGNORED, run.notes(line, ref + " : déjà à jour."));
                continue;
            }
            if (apply) {
                if (changes.containsKey("prénom")) known.setFirstName(cut(r.first(), 120));
                if (changes.containsKey("nom de famille")) known.setLastName(cut(r.last(), 120));
                if (changes.containsKey("téléphone")) known.setPhone(r.phone());
                if (changes.containsKey("e-mail")) known.setEmail(cut(r.email(), 255));
                if (changes.containsKey("adresse")) known.setAddress(cut(r.address(), 500));
                if (company != null) known.setSocieteId(company.id());
                contacts.save(known);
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
            List<String> row, int line, Map<ContactImportField, Integer> map, ImportRun run) {
        String first = ImportTable.cell(row, map.get(ContactImportField.FIRST_NAME));
        String last = ImportTable.cell(row, map.get(ContactImportField.LAST_NAME));
        String name = ImportTable.cell(row, map.get(ContactImportField.NAME));
        if (name == null) {
            name = Stream.of(first, last).filter(v -> v != null).collect(Collectors.joining(" "));
        }
        String phone = ImportTable.cell(row, map.get(ContactImportField.PHONE));
        String email = ImportTable.cell(row, map.get(ContactImportField.EMAIL));
        String address = ImportTable.cell(row, map.get(ContactImportField.ADDRESS));
        String company = ImportTable.cell(row, map.get(ContactImportField.COMPANY));
        String companyIce = ImportTable.cell(row, map.get(ContactImportField.COMPANY_ICE));
        if (name.isBlank()) {
            run.errors.add(new RowMessage(line, null, "Le nom manque."));
        } else if (email != null && !email.matches("[^@\\s]+@[^@\\s]+\\.\\w+")) {
            run.errors.add(new RowMessage(line, null, "Adresse e-mail non reconnue."));
        } else if (phone == null && email == null) {
            run.errors.add(new RowMessage(line, null, "Il faut un téléphone ou un e-mail."));
        } else if (phone != null && phone.length() > 50) {
            run.errors.add(new RowMessage(line, null, "Téléphone : 50 caractères au plus."));
        }
        if (phone != null && !PhoneNumbers.isReadable(phone)) {
            run.warnings.add(
                    new RowMessage(
                            line,
                            ContactImportField.PHONE.label(),
                            "Numéro non reconnu, gardé tel quel : à vérifier."));
        }
        return new Row(
                name,
                first,
                last,
                phone == null ? null : PhoneNumbers.canonical(phone),
                email == null ? null : email.toLowerCase(Locale.ROOT),
                address,
                company,
                companyIce);
    }

    private static Map<String, String> changes(ContactEntity c, Row r, DuplicateMode mode) {
        Map<String, String> out = new LinkedHashMap<>();
        consider(out, "prénom", c.getFirstName(), r.first(), mode);
        consider(out, "nom de famille", c.getLastName(), r.last(), mode);
        consider(out, "téléphone", c.getPhone(), r.phone(), mode);
        consider(out, "e-mail", c.getEmail(), r.email(), mode);
        consider(out, "adresse", c.getAddress(), r.address(), mode);
        return out;
    }

    private static void consider(
            Map<String, String> out, String label, String current, String file, DuplicateMode m) {
        if (file == null) {
            return; // une cellule vide n'efface jamais une valeur (EX-QDD-003)
        }
        boolean empty = current == null || current.isBlank();
        if (empty || (m == DuplicateMode.REPLACE && !file.equalsIgnoreCase(current))) {
            out.put(label, file);
        }
    }

    private static Map<ContactImportField, Integer> check(Map<String, Integer> mapping, int width) {
        Map<ContactImportField, Integer> map = new EnumMap<>(ContactImportField.class);
        mapping.forEach(
                (field, column) -> {
                    ContactImportField f;
                    try {
                        f = ContactImportField.valueOf(field);
                    } catch (IllegalArgumentException e) {
                        throw new IllegalArgumentException("Champ inconnu : " + cut(field, 40));
                    }
                    if (column == null || column < 0 || column >= width) {
                        throw new IllegalArgumentException(
                                "Colonne inexistante pour « " + f.label() + " ».");
                    }
                    map.put(f, column);
                });
        if (!map.containsKey(ContactImportField.NAME)
                && !map.containsKey(ContactImportField.LAST_NAME)) {
            throw new IllegalArgumentException("Associez une colonne au nom.");
        }
        if (!map.containsKey(ContactImportField.PHONE)
                && !map.containsKey(ContactImportField.EMAIL)) {
            throw new IllegalArgumentException("Associez une colonne au téléphone ou à l'e-mail.");
        }
        return map;
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
