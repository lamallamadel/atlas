package com.example.backend.listingimport;

import com.example.backend.deals.EntrustedPropertyService;
import com.example.backend.dto.AnnonceCreateRequest;
import com.example.backend.dto.AnnonceUpdateRequest;
import com.example.backend.dto.DossierCreateRequest;
import com.example.backend.dto.PartiePrenanteRequest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.ImportJobEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.DossierSource;
import com.example.backend.entity.enums.PartiePrenanteRole;
import com.example.backend.listingimport.ListingImportResult.RowMessage;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.people.PhoneNumbers;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.AnnonceService;
import com.example.backend.service.DossierService;
import com.example.backend.util.TenantContext;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Import d'annonces depuis Excel ou CSV (vague 3 du plan « 5 CRM », action 11 ; SF-31), en trois
 * temps : {@link #preview} lit le fichier et propose une correspondance des colonnes ; {@link
 * #simulate} passe chaque ligne par les contrôles de l'import sans rien écrire ; {@link
 * #importListings} relit le fichier, refait les contrôles et crée, ligne à ligne, une annonce en
 * brouillon et, si la ligne donne un propriétaire, un dossier de mandat (vente ou location) lié à
 * l'annonce. Un propriétaire déjà connu de l'agence (même téléphone ou même e-mail, sans nom
 * contraire) ou déjà vu plus haut dans le fichier est rattaché à sa fiche au lieu d'en créer une
 * autre (EX-QDD-013). Une annonce de même titre, ville et adresse déjà présente est complétée,
 * ignorée ou remplacée (brouillon seulement) selon le choix de l'agent ; une cellule vide n'efface
 * jamais une valeur. L'import tient en une transaction. Aucun message n'est envoyé aux
 * propriétaires, aucun consentement n'est créé (R-QDD-08).
 */
@Service
public class ListingImportService {

    static final String KIND = "LISTINGS";
    static final Set<ListingImportField> REQUIRED = EnumSet.of(ListingImportField.CITY);

    private final AnnonceService annonceService;
    private final AnnonceRepository annonceRepository;
    private final DossierService dossierService;
    private final DossierRepository dossierRepository;
    private final EntrustedPropertyService entrusted;
    private final ContactRepository contacts;
    private final ImportJobs jobs;

    public ListingImportService(
            AnnonceService annonceService,
            AnnonceRepository annonceRepository,
            DossierService dossierService,
            DossierRepository dossierRepository,
            EntrustedPropertyService entrusted,
            ContactRepository contacts,
            ImportJobs jobs) {
        this.annonceService = annonceService;
        this.annonceRepository = annonceRepository;
        this.dossierService = dossierService;
        this.dossierRepository = dossierRepository;
        this.entrusted = entrusted;
        this.contacts = contacts;
        this.jobs = jobs;
    }

    public ListingImportPreview preview(String filename, byte[] bytes) {
        return preview(filename, bytes, null);
    }

    public ListingImportPreview preview(String filename, byte[] bytes, String sheet) {
        ImportTable table = ImportFileReader.read(filename, bytes, sheet);
        List<ListingImportPreview.Field> fields = new ArrayList<>();
        for (ListingImportField f : ListingImportField.values()) {
            fields.add(new ListingImportPreview.Field(f.name(), f.label(), REQUIRED.contains(f)));
        }
        return ListingImportPreview.of(
                filename,
                table,
                h -> {
                    ListingImportField f = ListingImportField.suggest(h);
                    return f == null ? null : f.name();
                },
                fields);
    }

    @Transactional(readOnly = true)
    public ImportReport simulate(
            String filename,
            byte[] bytes,
            String sheet,
            Map<ListingImportField, Integer> mapping,
            AnnonceType defaultType,
            DuplicateMode duplicates) {
        return run(filename, bytes, sheet, mapping, defaultType, duplicates, false, null, Map.of());
    }

    /**
     * @param mapping champ → index de colonne (à partir de 0)
     * @param defaultType transaction des lignes sans colonne ou valeur de transaction (SALE ou
     *     RENT) ; obligatoire si la colonne Transaction n'est pas associée
     * @param linkOwners lignes cochées par l'agent → fiche du propriétaire déjà connu que la
     *     simulation a proposée ; une ligne absente, ou dont la fiche ne correspond plus, reçoit un
     *     nouveau propriétaire (EX-QDD-013, EX-CRM-003)
     */
    @Transactional
    public ImportReport importListings(
            String filename,
            byte[] bytes,
            String sheet,
            Map<ListingImportField, Integer> mapping,
            AnnonceType defaultType,
            DuplicateMode duplicates,
            Map<Integer, ImportOutcome> expected,
            Map<Integer, Long> linkOwners) {
        return run(
                filename,
                bytes,
                sheet,
                mapping,
                defaultType,
                duplicates,
                true,
                expected,
                linkOwners == null ? Map.of() : linkOwners);
    }

    /** Import direct, sans simulation ni choix : compléter les annonces déjà présentes. */
    @Transactional
    public ImportReport importListings(
            String filename,
            byte[] bytes,
            Map<ListingImportField, Integer> mapping,
            AnnonceType defaultType) {
        return run(filename, bytes, null, mapping, defaultType, null, true, null, Map.of());
    }

    /** Propriétaire de la ligne déjà décidé : fiche connue (id) ou ligne qui l'a apporté. */
    private record OwnerChoice(Long contactId, Integer line, String label, String name) {

        OwnerChoice(Long contactId, Integer line, String label) {
            this(contactId, line, label, "");
        }

        /** Même personne : un des deux noms manque, ou ils sont égaux (sans accents ni casse). */
        boolean sameName(String other) {
            return name == null || name.isEmpty() || other.isEmpty() || name.equals(other);
        }
    }

    private ImportReport run(
            String filename,
            byte[] bytes,
            String sheet,
            Map<ListingImportField, Integer> mapping,
            AnnonceType defaultType,
            DuplicateMode duplicates,
            boolean apply,
            Map<Integer, ImportOutcome> expected,
            Map<Integer, Long> linkOwners) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        ImportTable table = ImportFileReader.read(filename, bytes, sheet);
        Map<ListingImportField, Integer> map = checkMapping(mapping, table.headers().size());
        if (!map.containsKey(ListingImportField.TYPE) && defaultType == null) {
            throw new IllegalArgumentException(
                    "Choisissez si les annonces sont en vente ou en location, ou associez la"
                            + " colonne Transaction.");
        }
        ImportRun run = new ImportRun(KIND, filename, table, apply, duplicates);
        ImportJobEntity job = apply ? jobs.start(orgId, KIND, filename, table.sheet()) : null;

        int ownersCreated = 0;
        int ownersLinked = 0;
        List<ImportReport.OwnerProposal> proposals = new ArrayList<>();
        Map<String, Integer> seenInFile = new HashMap<>();
        // Téléphone ou e-mail d'un propriétaire déjà décidé plus haut dans le fichier.
        Map<String, OwnerChoice> ownersInFile = new HashMap<>();

        for (int i = 0; i < table.rows().size(); i++) {
            List<String> row = table.rows().get(i);
            if (ImportFileReader.isBlank(row)) {
                continue;
            }
            int line = table.firstDataRow() + i;
            int before = run.errors.size();
            ParsedRow parsed = parse(row, line, map, defaultType, run.errors, run.warnings);
            if (parsed == null) {
                run.refuse(line, before);
                continue;
            }
            String key =
                    parsed.listing.getTitle()
                            + "|"
                            + parsed.listing.getCity()
                            + "|"
                            + parsed.listing.getAddress();
            Integer firstLine = seenInFile.putIfAbsent(key, line);
            if (firstLine != null) {
                run.line(
                        line,
                        ImportOutcome.IGNORED,
                        run.notes(line, "Même annonce qu'à la ligne " + firstLine + "."));
                continue;
            }
            Annonce existing =
                    annonceRepository
                            .findFirstByOrgIdAndTitleAndCityAndAddress(
                                    orgId,
                                    parsed.listing.getTitle(),
                                    parsed.listing.getCity(),
                                    parsed.listing.getAddress())
                            .orElse(null);
            if (existing != null) {
                existingListing(existing, parsed, line, run);
                continue;
            }

            String ownerNote = "";
            if (parsed.owner != null) {
                int proposed = proposals.size();
                OwnerChoice choice =
                        owner(orgId, parsed, line, ownersInFile, run, linkOwners, proposals);
                if (proposals.size() > proposed) {
                    // Simulation : propriétaire connu proposé, ni créé ni rattaché tant que
                    // l'agent n'a pas choisi.
                    ownerNote = " " + choice.label();
                } else if (choice.contactId() == null && choice.line() == null) {
                    ownersCreated++;
                    ownerNote =
                            " "
                                    + (choice.label() == null
                                            ? "Nouveau propriétaire."
                                            : choice.label());
                } else {
                    ownersLinked++;
                    ownerNote = " " + choice.label();
                }
                if (apply) {
                    Long contactId = createRow(parsed, choice, ownersInFile, job);
                    remember(ownersInFile, parsed, new OwnerChoice(contactId, line, null, ""));
                } else {
                    remember(
                            ownersInFile,
                            parsed,
                            new OwnerChoice(choice.contactId(), line, null, ""));
                }
            } else if (apply) {
                annonceService.create(parsed.listing);
            }
            run.line(
                    line,
                    ImportOutcome.CREATED,
                    run.notes(line, ("Nouvelle annonce en brouillon." + ownerNote).strip()));
        }
        if (job != null) {
            jobs.finish(job, run);
        }
        return run.report(
                expected, ownersCreated, ownersLinked, proposals, job == null ? null : job.getId());
    }

    /** Annonce déjà présente (même titre, ville et adresse) : compléter, ignorer ou remplacer. */
    private void existingListing(Annonce existing, ParsedRow parsed, int line, ImportRun run) {
        String ref = "Annonce déjà présente (n° " + existing.getId() + ")";
        if (run.duplicates == DuplicateMode.IGNORE) {
            run.line(line, ImportOutcome.IGNORED, run.notes(line, ref + " : ignorée."));
            return;
        }
        boolean replace =
                run.duplicates == DuplicateMode.REPLACE
                        && existing.getStatus() == AnnonceStatus.DRAFT;
        AnnonceUpdateRequest update = new AnnonceUpdateRequest();
        List<String> fields = new ArrayList<>();
        AnnonceCreateRequest l = parsed.listing;
        if (l.getDescription() != null
                && (blank(existing.getDescription())
                        || (replace && !l.getDescription().equals(existing.getDescription())))) {
            update.setDescription(l.getDescription());
            fields.add("description");
        }
        if (l.getPrice() != null
                && (existing.getPrice() == null
                        || (replace && l.getPrice().compareTo(existing.getPrice()) != 0))) {
            update.setPrice(l.getPrice());
            fields.add("prix");
        }
        if (l.getSurface() != null
                && (existing.getSurface() == null
                        || (replace && !l.getSurface().equals(existing.getSurface())))) {
            update.setSurface(l.getSurface());
            fields.add("surface");
        }
        if (l.getCategory() != null
                && (blank(existing.getCategory())
                        || (replace && !l.getCategory().equals(existing.getCategory())))) {
            update.setCategory(l.getCategory());
            fields.add("type de bien");
        }
        String owner =
                parsed.owner == null
                        ? ""
                        : " Le propriétaire de la ligne n'est pas repris : l'annonce existe déjà.";
        String published =
                run.duplicates == DuplicateMode.REPLACE && !replace
                        ? " Annonce déjà publiée : seuls ses champs vides sont remplis."
                        : "";
        if (fields.isEmpty()) {
            run.line(
                    line,
                    ImportOutcome.IGNORED,
                    run.notes(line, ref + " : déjà à jour." + published + owner));
            return;
        }
        if (run.apply) {
            annonceService.update(existing.getId(), update);
        }
        String verb = replace ? "remplacé" : "ajouté";
        run.line(
                line,
                ImportOutcome.COMPLETED,
                run.notes(
                        line,
                        ref
                                + " : "
                                + String.join(", ", fields)
                                + " "
                                + verb
                                + (fields.size() > 1 ? "s" : "")
                                + "."
                                + published
                                + owner));
    }

    private static boolean blank(String v) {
        return v == null || v.isBlank();
    }

    /** Propriétaire décidé à cette ligne, retrouvé par téléphone ou e-mail et par nom. */
    private static void remember(
            Map<String, OwnerChoice> ownersInFile, ParsedRow parsed, OwnerChoice choice) {
        String name = ListingImportField.normalize(parsed.owner.getLeadName());
        for (String k : ownerKeys(parsed)) {
            ownersInFile.putIfAbsent(
                    k + "|" + name, new OwnerChoice(choice.contactId(), choice.line(), null, name));
            if (name.isEmpty()) {
                ownersInFile.putIfAbsent(
                        k + "|", new OwnerChoice(choice.contactId(), choice.line(), null, name));
            }
        }
    }

    /** Clés d'un propriétaire : téléphone (forme internationale) et e-mail sans majuscules. */
    private static List<String> ownerKeys(ParsedRow parsed) {
        List<String> keys = new ArrayList<>();
        if (parsed.owner.getLeadPhone() != null) {
            keys.add(
                    "p:"
                            + com.example.backend.owner.PhoneNumbers.canonical(
                                            parsed.owner.getLeadPhone())
                                    .replaceAll("[\\s.\\-()]", ""));
        }
        if (parsed.ownerEmail != null) {
            keys.add("e:" + parsed.ownerEmail.toLowerCase(Locale.ROOT));
        }
        return keys;
    }

    /**
     * Propriétaire déjà vu dans le fichier ou déjà connu de l'agence : même téléphone ou même
     * e-mail (R-QDD-02), à moins que les deux noms soient donnés et différents. Une fiche
     * confidentielle n'est jamais proposée. Une fiche déjà connue est seulement proposée : la
     * simulation la liste, et l'import ne la rattache que si l'agent a coché la ligne pour cette
     * même fiche (EX-QDD-013, EX-CRM-003) ; sinon la ligne reçoit un nouveau propriétaire.
     */
    private OwnerChoice owner(
            String orgId,
            ParsedRow parsed,
            int line,
            Map<String, OwnerChoice> ownersInFile,
            ImportRun run,
            Map<Integer, Long> linkOwners,
            List<ImportReport.OwnerProposal> proposals) {
        String rowName = ListingImportField.normalize(parsed.owner.getLeadName());
        for (String k : ownerKeys(parsed)) {
            OwnerChoice seen = ownersInFile.get(k + "|" + rowName);
            if (seen == null) {
                seen = ownersInFile.get(k + "|");
            }
            if (seen != null && seen.sameName(rowName)) {
                return new OwnerChoice(
                        seen.contactId(),
                        seen.line(),
                        "Même propriétaire qu'à la ligne " + seen.line() + ".");
            }
        }
        String phone = parsed.owner.getLeadPhone();
        List<ContactEntity> same =
                contacts
                        .findMatching(
                                orgId,
                                phone == null ? List.of("-") : PhoneNumbers.variants(phone),
                                parsed.ownerEmail == null ? "-" : parsed.ownerEmail)
                        .stream()
                        .filter(c -> !c.isConfidential())
                        .toList();
        String name = ListingImportField.normalize(parsed.owner.getLeadName());
        for (ContactEntity c : same) {
            String known = ListingImportField.normalize(c.getDisplayName());
            if (name.isEmpty() || known.isEmpty() || name.equals(known)) {
                String who = c.getDisplayName() == null ? "sans nom" : c.getDisplayName();
                if (!run.apply) {
                    proposals.add(new ImportReport.OwnerProposal(line, c.getId(), who));
                    return new OwnerChoice(
                            null,
                            null,
                            "Propriétaire déjà connu ("
                                    + who
                                    + ") : cochez la ligne pour"
                                    + " le rattacher à sa fiche, sinon un nouveau propriétaire"
                                    + " est créé.");
                }
                if (c.getId().equals(linkOwners.get(line))) {
                    return new OwnerChoice(
                            c.getId(),
                            null,
                            "Propriétaire déjà connu (" + who + ") : rattaché à sa fiche.");
                }
                return new OwnerChoice(
                        null,
                        null,
                        "Propriétaire déjà connu ("
                                + who
                                + ") non coché : nouveau"
                                + " propriétaire.");
            }
        }
        if (!same.isEmpty()) {
            run.warnings.add(
                    new RowMessage(
                            line,
                            ListingImportField.OWNER_PHONE.label(),
                            "Téléphone ou e-mail déjà connu sous un autre nom : propriétaire"
                                    + " ajouté comme une autre personne."));
        }
        return new OwnerChoice(null, null, null);
    }

    /** Écrit la ligne ; rend la fiche du propriétaire. */
    private Long createRow(
            ParsedRow parsed,
            OwnerChoice choice,
            Map<String, OwnerChoice> ownersInFile,
            ImportJobEntity job) {
        Long annonceId = annonceService.create(parsed.listing).getId();
        Long dossierId = dossierService.create(parsed.owner).getId();
        // Le dossier de mandat précède la publication : il est lié à l'annonce encore en brouillon
        // (la création ordinaire ne le permet qu'aux dossiers de prospects sur annonce publiée).
        var dossier = dossierRepository.findById(dossierId).orElseThrow();
        dossier.setAnnonceId(annonceId);
        dossier.setLeadEmail(parsed.ownerEmail);
        dossierRepository.save(dossier);
        Long known = choice.contactId();
        Long contactId = entrusted.linkImported(annonceId, dossier, known);
        contacts.findById(contactId)
                .ifPresent(
                        c -> {
                            if (known == null) {
                                c.setImportJobId(job.getId());
                                contacts.save(c);
                            } else if (blank(c.getEmail()) && parsed.ownerEmail != null) {
                                // Compléter : seul un champ vide de la fiche connue est rempli.
                                c.setEmail(parsed.ownerEmail);
                                contacts.save(c);
                            }
                        });
        return contactId;
    }

    private Map<ListingImportField, Integer> checkMapping(
            Map<ListingImportField, Integer> mapping, int columnCount) {
        Map<ListingImportField, Integer> map = new EnumMap<>(ListingImportField.class);
        Map<Integer, ListingImportField> byColumn = new HashMap<>();
        if (mapping != null) {
            mapping.forEach(
                    (field, column) -> {
                        if (field == null || column == null) return;
                        if (column < 0 || column >= columnCount) {
                            throw new IllegalArgumentException(
                                    "Colonne inconnue pour « " + field.label() + " ».");
                        }
                        ListingImportField other = byColumn.put(column, field);
                        if (other != null) {
                            throw new IllegalArgumentException(
                                    "Une même colonne ne peut pas remplir « "
                                            + other.label()
                                            + " » et « "
                                            + field.label()
                                            + " ».");
                        }
                        map.put(field, column);
                    });
        }
        for (ListingImportField f : REQUIRED) {
            if (!map.containsKey(f)) {
                throw new IllegalArgumentException(
                        "Associez une colonne au champ obligatoire « " + f.label() + " ».");
            }
        }
        return map;
    }

    private record ParsedRow(
            AnnonceCreateRequest listing, DossierCreateRequest owner, String ownerEmail) {}

    /**
     * Ligne lue et vérifiée ; {@code null} (et erreurs ajoutées) si elle ne peut pas être importée.
     */
    private ParsedRow parse(
            List<String> row,
            int line,
            Map<ListingImportField, Integer> map,
            AnnonceType defaultType,
            List<RowMessage> errors,
            List<RowMessage> warnings) {
        int errorsBefore = errors.size();
        String title = value(row, map, ListingImportField.TITLE);
        String city = value(row, map, ListingImportField.CITY);
        String address = value(row, map, ListingImportField.ADDRESS);
        String description = value(row, map, ListingImportField.DESCRIPTION);

        if (city == null) {
            errors.add(error(line, ListingImportField.CITY, "Ville manquante."));
        }

        AnnonceType type = defaultType;
        String rawType = value(row, map, ListingImportField.TYPE);
        if (rawType != null) {
            type = ListingImportValues.type(rawType);
            if (type == null) {
                errors.add(
                        error(
                                line,
                                ListingImportField.TYPE,
                                "« " + rawType + " » : attendu Vente ou Location."));
            }
        } else if (type == null) {
            errors.add(error(line, ListingImportField.TYPE, "Transaction manquante."));
        }

        String rawCategory = value(row, map, ListingImportField.CATEGORY);
        String category = ListingImportValues.category(rawCategory);
        if (rawCategory != null && category == null) {
            warnings.add(
                    new RowMessage(
                            line,
                            ListingImportField.CATEGORY.label(),
                            "« "
                                    + rawCategory
                                    + " » ne correspond à aucun type de bien : laissé vide, à"
                                    + " choisir sur l'annonce."));
        }

        BigDecimal price = null;
        String rawPrice = value(row, map, ListingImportField.PRICE);
        if (rawPrice != null) {
            price = ListingImportValues.number(rawPrice);
            if (price == null
                    || price.signum() <= 0
                    || price.compareTo(new BigDecimal("1e13")) >= 0) {
                errors.add(
                        error(
                                line,
                                ListingImportField.PRICE,
                                "« " + rawPrice + " » n'est pas un prix."));
                price = null;
            }
        }

        Double surface = null;
        String rawSurface = value(row, map, ListingImportField.SURFACE);
        if (rawSurface != null) {
            BigDecimal s = ListingImportValues.number(rawSurface);
            if (s == null || s.signum() <= 0 || s.compareTo(new BigDecimal("1000000")) >= 0) {
                errors.add(
                        error(
                                line,
                                ListingImportField.SURFACE,
                                "« " + rawSurface + " » n'est pas une surface."));
            } else {
                surface = s.doubleValue();
            }
        }

        String rawCurrency = value(row, map, ListingImportField.CURRENCY);
        String currency = ListingImportValues.currency(rawCurrency);
        if (currency == null) {
            errors.add(
                    error(
                            line,
                            ListingImportField.CURRENCY,
                            "Devise « " + rawCurrency + " » inconnue."));
        }

        if (title == null && city != null) {
            title = ListingImportValues.categoryLabel(category) + " à " + city;
        }
        checkLength(title, 500, ListingImportField.TITLE, line, errors);
        checkLength(city, 255, ListingImportField.CITY, line, errors);
        checkLength(address, 500, ListingImportField.ADDRESS, line, errors);
        checkLength(description, 10000, ListingImportField.DESCRIPTION, line, errors);

        DossierCreateRequest owner = owner(row, map, line, type, title, errors, warnings);

        if (errors.size() > errorsBefore) {
            return null;
        }

        AnnonceCreateRequest listing = new AnnonceCreateRequest();
        listing.setTitle(title);
        listing.setCity(city);
        listing.setAddress(address);
        listing.setDescription(description);
        listing.setType(type);
        listing.setCategory(category);
        listing.setPrice(price);
        listing.setSurface(surface);
        listing.setCurrency(currency);
        listing.setStatus(AnnonceStatus.DRAFT);
        return new ParsedRow(
                listing,
                owner,
                owner == null ? null : value(row, map, ListingImportField.OWNER_EMAIL));
    }

    /** Dossier de mandat du propriétaire, si la ligne en donne un avec un téléphone. */
    private DossierCreateRequest owner(
            List<String> row,
            Map<ListingImportField, Integer> map,
            int line,
            AnnonceType type,
            String title,
            List<RowMessage> errors,
            List<RowMessage> warnings) {
        String name = value(row, map, ListingImportField.OWNER_NAME);
        String phone = value(row, map, ListingImportField.OWNER_PHONE);
        String email = value(row, map, ListingImportField.OWNER_EMAIL);
        if (name == null && phone == null && email == null) {
            return null;
        }
        checkLength(name, 255, ListingImportField.OWNER_NAME, line, errors);
        checkLength(phone, 50, ListingImportField.OWNER_PHONE, line, errors);
        checkLength(email, 255, ListingImportField.OWNER_EMAIL, line, errors);
        if (email != null && !ListingImportValues.email(email)) {
            errors.add(
                    error(
                            line,
                            ListingImportField.OWNER_EMAIL,
                            "« " + email + " » n'est pas un e-mail."));
        }
        if (phone != null && !com.example.backend.owner.PhoneNumbers.isReadable(phone)) {
            warnings.add(
                    new RowMessage(
                            line,
                            ListingImportField.OWNER_PHONE.label(),
                            "Numéro non reconnu, gardé tel quel : à vérifier."));
        }
        if (phone == null) {
            warnings.add(
                    new RowMessage(
                            line,
                            ListingImportField.OWNER_PHONE.label(),
                            "Propriétaire sans téléphone : l'annonce est importée, le propriétaire"
                                    + " est à ajouter à la main."));
            return null;
        }
        DossierCreateRequest request = new DossierCreateRequest();
        request.setCaseType(
                type == AnnonceType.SALE || type == AnnonceType.EXCHANGE
                        ? "CRM_MANDATE_SALE"
                        : "CRM_MANDATE_RENT");
        request.setLeadName(name);
        request.setLeadPhone(phone);
        request.setSource(DossierSource.UNKNOWN);
        request.setLeadSource("Import Excel");
        request.setNotes("Propriétaire importé avec l'annonce « " + title + " ».");
        PartiePrenanteRequest party = new PartiePrenanteRequest();
        party.setRole(PartiePrenanteRole.OWNER);
        party.setName(name);
        party.setPhone(phone);
        party.setEmail(email);
        request.setInitialParty(party);
        return request;
    }

    private static String value(
            List<String> row, Map<ListingImportField, Integer> map, ListingImportField field) {
        return ImportTable.cell(row, map.get(field));
    }

    private static void checkLength(
            String value, int max, ListingImportField field, int line, List<RowMessage> errors) {
        if (value != null && value.length() > max) {
            errors.add(error(line, field, max + " caractères au plus."));
        }
    }

    private static RowMessage error(int line, ListingImportField field, String message) {
        return new RowMessage(line, field.label(), message);
    }
}
