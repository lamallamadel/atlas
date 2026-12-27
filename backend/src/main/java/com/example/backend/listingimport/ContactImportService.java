package com.example.backend.listingimport;

import com.example.backend.listingimport.ListingImportResult.RowMessage;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.people.PhoneNumbers;
import com.example.backend.util.TenantContext;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Import de contacts seuls, sans dossier. Une personne déjà connue (même nom, et même téléphone ou
 * même e-mail) est ignorée ; un téléphone connu sous un autre nom crée une autre personne et le
 * signale. Rien n'est fusionné, aucun consentement n'est déduit, aucun message n'est envoyé.
 */
@Service
public class ContactImportService {

    private final ContactRepository contacts;

    public ContactImportService(ContactRepository contacts) {
        this.contacts = contacts;
    }

    public ListingImportPreview preview(String filename, byte[] bytes) {
        ImportTable table = ImportFileReader.read(filename, bytes);
        Set<ContactImportField> taken = EnumSet.noneOf(ContactImportField.class);
        List<ListingImportPreview.Column> columns = new ArrayList<>();
        for (int c = 0; c < table.headers().size(); c++) {
            int index = c;
            List<String> samples =
                    table.rows().stream()
                            .map(row -> ImportTable.cell(row, index))
                            .filter(v -> v != null)
                            .limit(3)
                            .map(v -> cut(v, 80))
                            .toList();
            ContactImportField f = ContactImportField.suggest(table.headers().get(c));
            columns.add(
                    new ListingImportPreview.Column(
                            c,
                            table.headers().get(c),
                            samples,
                            f == null || !taken.add(f) ? null : f.name()));
        }
        List<ListingImportPreview.Field> fields =
                Stream.of(ContactImportField.values())
                        .map(f -> new ListingImportPreview.Field(f.name(), f.label(), false))
                        .toList();
        int filled = (int) table.rows().stream().filter(ContactImportService::isFilled).count();
        return new ListingImportPreview(filename, filled, columns, fields);
    }

    /**
     * @param mapping champ → index de colonne (à partir de 0)
     */
    @Transactional
    public ContactImportResult importContacts(
            String filename, byte[] bytes, Map<String, Integer> mapping) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        ImportTable table = ImportFileReader.read(filename, bytes);
        Map<ContactImportField, Integer> map = check(mapping, table.headers().size());

        List<RowMessage> errors = new ArrayList<>();
        List<RowMessage> warnings = new ArrayList<>();
        Set<String> inFile = new HashSet<>();
        int total = 0;
        int created = 0;
        int known = 0;
        for (int i = 0; i < table.rows().size(); i++) {
            List<String> row = table.rows().get(i);
            if (!isFilled(row)) {
                continue;
            }
            total++;
            int line = table.firstDataRow() + i;
            String first = ImportTable.cell(row, map.get(ContactImportField.FIRST_NAME));
            String last = ImportTable.cell(row, map.get(ContactImportField.LAST_NAME));
            String name = ImportTable.cell(row, map.get(ContactImportField.NAME));
            if (name == null) {
                name =
                        Stream.of(first, last)
                                .filter(v -> v != null)
                                .collect(Collectors.joining(" "));
            }
            String rawPhone = ImportTable.cell(row, map.get(ContactImportField.PHONE));
            String phone =
                    rawPhone == null
                            ? null
                            : com.example.backend.owner.PhoneNumbers.normalize(rawPhone)
                                    .orElse(null);
            String email = ImportTable.cell(row, map.get(ContactImportField.EMAIL));
            String problem =
                    name.isBlank()
                            ? "Le nom manque."
                            : rawPhone != null && phone == null
                                    ? "Numéro de téléphone non reconnu."
                                    : email != null && !email.matches("[^@\\s]+@[^@\\s]+\\.\\w+")
                                            ? "Adresse e-mail non reconnue."
                                            : phone == null && email == null
                                                    ? "Il faut un téléphone ou un e-mail."
                                                    : null;
            if (problem != null) {
                errors.add(new RowMessage(line, null, problem));
                continue;
            }
            email = email == null ? null : email.toLowerCase(Locale.ROOT);
            String key = ListingImportField.normalize(name);
            List<ContactEntity> sameDetails =
                    contacts
                            .findMatching(
                                    orgId,
                                    phone == null ? List.of("-") : PhoneNumbers.variants(phone),
                                    email == null ? "-" : email)
                            .stream()
                            .filter(c -> !c.isConfidential())
                            .toList();
            boolean samePerson =
                    sameDetails.stream()
                            .anyMatch(
                                    c ->
                                            key.equals(
                                                    ListingImportField.normalize(
                                                            c.getDisplayName())));
            boolean repeated =
                    Stream.of(phone, email)
                            .filter(v -> v != null)
                            .map(v -> !inFile.add(key + "|" + v))
                            .reduce(false, Boolean::logicalOr);
            if (samePerson || repeated) {
                known++;
                continue;
            }
            if (!sameDetails.isEmpty()) {
                warnings.add(
                        new RowMessage(
                                line,
                                null,
                                "Téléphone ou e-mail déjà connu sous un autre nom : ajouté comme"
                                        + " une autre personne."));
            }
            ContactEntity contact = new ContactEntity();
            contact.setOrgId(orgId);
            contact.setDisplayName(cut(name, 255));
            contact.setFirstName(cut(first, 120));
            contact.setLastName(cut(last, 120));
            contact.setPhone(phone);
            contact.setEmail(cut(email, 255));
            contact.setAddress(
                    cut(ImportTable.cell(row, map.get(ContactImportField.ADDRESS)), 500));
            contacts.save(contact);
            created++;
        }
        return new ContactImportResult(total, created, known, errors, warnings);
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

    private static boolean isFilled(List<String> row) {
        return row.stream().anyMatch(v -> v != null && !v.isBlank());
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
