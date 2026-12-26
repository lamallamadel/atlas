package com.example.backend.listingimport;

import com.example.backend.deals.EntrustedPropertyService;
import com.example.backend.dto.AnnonceCreateRequest;
import com.example.backend.dto.DossierCreateRequest;
import com.example.backend.dto.PartiePrenanteRequest;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.DossierSource;
import com.example.backend.entity.enums.PartiePrenanteRole;
import com.example.backend.listingimport.ListingImportResult.RowMessage;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Import d'annonces depuis Excel ou CSV (vague 3 du plan « 5 CRM », action 11), en deux temps :
 * {@link #preview} lit le fichier et propose une correspondance des colonnes sans rien écrire ;
 * {@link #importListings} crée, ligne à ligne, une annonce en brouillon et, si la ligne donne un
 * propriétaire, un dossier de mandat (vente ou location) lié à l'annonce avec ce propriétaire.
 * Chaque ligne est entièrement vérifiée avant toute écriture : une ligne refusée est signalée et
 * n'empêche pas les autres ; l'import tient en une transaction, comme l'import de leads. Une
 * annonce de même titre, ville et adresse déjà présente dans l'agence est ignorée, pour qu'un
 * fichier corrigé puisse être réimporté sans doublon. Aucun message n'est envoyé aux propriétaires.
 */
@Service
public class ListingImportService {

    static final Set<ListingImportField> REQUIRED = EnumSet.of(ListingImportField.CITY);

    private final AnnonceService annonceService;
    private final AnnonceRepository annonceRepository;
    private final DossierService dossierService;
    private final DossierRepository dossierRepository;
    private final EntrustedPropertyService entrusted;

    public ListingImportService(
            AnnonceService annonceService,
            AnnonceRepository annonceRepository,
            DossierService dossierService,
            DossierRepository dossierRepository,
            EntrustedPropertyService entrusted) {
        this.annonceService = annonceService;
        this.annonceRepository = annonceRepository;
        this.dossierService = dossierService;
        this.dossierRepository = dossierRepository;
        this.entrusted = entrusted;
    }

    public ListingImportPreview preview(String filename, byte[] bytes) {
        ImportTable table = ImportFileReader.read(filename, bytes);
        Set<ListingImportField> taken = EnumSet.noneOf(ListingImportField.class);
        List<ListingImportPreview.Column> columns = new ArrayList<>();
        for (int c = 0; c < table.headers().size(); c++) {
            List<String> samples = new ArrayList<>();
            for (List<String> row : table.rows()) {
                String v = ImportTable.cell(row, c);
                if (v != null) {
                    samples.add(v.length() > 80 ? v.substring(0, 80) + "…" : v);
                }
                if (samples.size() == 3) break;
            }
            ListingImportField suggested = ListingImportField.suggest(table.headers().get(c));
            if (suggested != null && !taken.add(suggested)) {
                suggested = null;
            }
            columns.add(
                    new ListingImportPreview.Column(
                            c,
                            table.headers().get(c),
                            samples,
                            suggested == null ? null : suggested.name()));
        }
        List<ListingImportPreview.Field> fields = new ArrayList<>();
        for (ListingImportField f : ListingImportField.values()) {
            fields.add(new ListingImportPreview.Field(f.name(), f.label(), REQUIRED.contains(f)));
        }
        return new ListingImportPreview(filename, countFilled(table), columns, fields);
    }

    /**
     * @param mapping champ → index de colonne (à partir de 0)
     * @param defaultType transaction des lignes sans colonne ou valeur de transaction (SALE ou
     *     RENT) ; obligatoire si la colonne Transaction n'est pas associée
     */
    @Transactional
    public ListingImportResult importListings(
            String filename,
            byte[] bytes,
            Map<ListingImportField, Integer> mapping,
            AnnonceType defaultType) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        ImportTable table = ImportFileReader.read(filename, bytes);
        Map<ListingImportField, Integer> map = checkMapping(mapping, table.headers().size());
        if (!map.containsKey(ListingImportField.TYPE) && defaultType == null) {
            throw new IllegalArgumentException(
                    "Choisissez si les annonces sont en vente ou en location, ou associez la"
                            + " colonne Transaction.");
        }

        List<RowMessage> errors = new ArrayList<>();
        List<RowMessage> warnings = new ArrayList<>();
        int created = 0;
        int owners = 0;
        int duplicates = 0;
        int total = 0;
        Set<String> seenInFile = new HashSet<>();
        // Même nom et même téléphone dans le fichier : une seule personne. Un contact déjà connu de
        // l'agence reste proposé sur le dossier, jamais fusionné ici (ADR 0015).
        Map<String, Long> ownersInFile = new HashMap<>();

        for (int i = 0; i < table.rows().size(); i++) {
            List<String> row = table.rows().get(i);
            if (ImportFileReader.isBlank(row)) {
                continue;
            }
            total++;
            int line = table.firstDataRow() + i;
            ParsedRow parsed = parse(row, line, map, defaultType, errors, warnings);
            if (parsed == null) {
                continue;
            }
            String key =
                    parsed.listing.getTitle()
                            + "|"
                            + parsed.listing.getCity()
                            + "|"
                            + parsed.listing.getAddress();
            if (!seenInFile.add(key)
                    || annonceRepository.existsByOrgIdAndTitleAndCityAndAddress(
                            orgId,
                            parsed.listing.getTitle(),
                            parsed.listing.getCity(),
                            parsed.listing.getAddress())) {
                duplicates++;
                warnings.add(
                        new RowMessage(
                                line,
                                null,
                                "Annonce déjà présente (même titre, ville et adresse) : ignorée."));
                continue;
            }
            if (createRow(parsed, ownersInFile)) {
                owners++;
            }
            created++;
        }
        return new ListingImportResult(total, created, owners, duplicates, errors, warnings);
    }

    private boolean createRow(ParsedRow parsed, Map<String, Long> ownersInFile) {
        Long annonceId = annonceService.create(parsed.listing).getId();
        if (parsed.owner == null) {
            return false;
        }
        Long dossierId = dossierService.create(parsed.owner).getId();
        // Le dossier de mandat précède la publication : il est lié à l'annonce encore en brouillon
        // (la création ordinaire ne le permet qu'aux dossiers de prospects sur annonce publiée).
        var dossier = dossierRepository.findById(dossierId).orElseThrow();
        dossier.setAnnonceId(annonceId);
        dossier.setLeadEmail(parsed.ownerEmail);
        dossierRepository.save(dossier);
        if (dossier.getLeadName() != null) {
            String person =
                    dossier.getLeadName().strip().toLowerCase(Locale.ROOT)
                            + "|"
                            + PhoneNumbers.variants(dossier.getLeadPhone()).stream()
                                    .min(String::compareTo)
                                    .orElse(dossier.getLeadPhone());
            ownersInFile.put(
                    person, entrusted.linkImported(annonceId, dossier, ownersInFile.get(person)));
        }
        return true;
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

    private static int countFilled(ImportTable table) {
        return (int) table.rows().stream().filter(r -> !ImportFileReader.isBlank(r)).count();
    }
}
