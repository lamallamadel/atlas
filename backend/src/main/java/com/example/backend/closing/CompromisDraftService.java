package com.example.backend.closing;

import com.example.backend.deals.DealConversionService;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.MandateOfferEntity;
import com.example.backend.entity.PartiePrenanteEntity;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.PartiePrenanteRole;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MandateOfferRepository;
import com.example.backend.repository.MandateRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.PartiePrenanteRepository;
import com.example.backend.repository.PropertyRepository;
import com.example.backend.util.TenantContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.HtmlUtils;

/**
 * Projet de compromis de vente (droit marocain, prix en dirhams) pré-rempli depuis le dossier :
 * parties inscrites, bien du mandat (titre foncier compris), offre acceptée, honoraires du mandat
 * et conditions suspensives suivies. Rien n'est inventé : chaque donnée absente reste un champ « à
 * compléter », listé à part. Le document est un <strong>brouillon à faire relire et compléter par
 * le notaire ou l'adoul</strong> avant toute signature.
 */
@Service
public class CompromisDraftService {

    public static final String MISSING = "[à compléter]";
    public static final String CATEGORY = "COMPROMIS_BROUILLON";
    static final int DEFAULT_DEPOSIT_PERCENT = 10;

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);

    private final DossierRepository dossiers;
    private final PartiePrenanteRepository parties;
    private final MandateRepository mandates;
    private final MandateOfferRepository offers;
    private final PropertyRepository properties;
    private final AnnonceRepository annonces;
    private final OrganizationRepository organizations;
    private final ClosingConditionRepository conditions;
    private final OrgScope orgScope;
    private final CompromisClauseRepository clauses;

    public CompromisDraftService(
            DossierRepository dossiers,
            PartiePrenanteRepository parties,
            MandateRepository mandates,
            MandateOfferRepository offers,
            PropertyRepository properties,
            AnnonceRepository annonces,
            OrganizationRepository organizations,
            ClosingConditionRepository conditions,
            OrgScope orgScope,
            CompromisClauseRepository clauses) {
        this.dossiers = dossiers;
        this.parties = parties;
        this.mandates = mandates;
        this.offers = offers;
        this.properties = properties;
        this.annonces = annonces;
        this.organizations = organizations;
        this.conditions = conditions;
        this.orgScope = orgScope;
        this.clauses = clauses;
    }

    public record Section(String heading, List<String> paragraphs) {}

    /**
     * @param missing champs à compléter, dans l'ordre du document
     * @param warnings points à vérifier (prix affiché faute d'offre acceptée, liste de conditions
     *     non adaptée…)
     */
    public record Draft(
            String title,
            String notice,
            List<Section> sections,
            List<String> missing,
            List<String> warnings) {}

    @Transactional(readOnly = true)
    public Draft draft(Long dossierId, Integer depositPercent) {
        String orgId = TenantContext.getOrgId();
        Dossier d =
                dossiers.findById(dossierId)
                        .filter(x -> orgId != null && orgId.equals(x.getOrgId()))
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        int deposit =
                depositPercent == null
                        ? DEFAULT_DEPOSIT_PERCENT
                        : Math.max(0, Math.min(100, depositPercent));
        Set<String> missing = new LinkedHashSet<>();
        List<String> warnings = new ArrayList<>();

        List<PartiePrenanteEntity> ps = parties.findByDossierId(d.getId());
        Optional<MandateEntity> mandate = mandates.findByDossierId(d.getId());
        PropertyEntity property =
                mandate.map(MandateEntity::getPropertyId)
                        .flatMap(id -> orgScope.unfiltered(() -> properties.findById(id)))
                        .orElse(null);
        Annonce annonce =
                d.getAnnonceId() == null ? null : annonces.findById(d.getAnnonceId()).orElse(null);
        MandateOfferEntity accepted =
                mandate.map(
                                m ->
                                        offers
                                                .findByMandateIdOrderByCreatedAtDesc(m.getId())
                                                .stream()
                                                .filter(
                                                        o ->
                                                                MandateOfferEntity.OFFER_ACCEPTED
                                                                        .equals(o.getStatus()))
                                                .findFirst()
                                                .orElse(null))
                        .orElse(null);
        String caseType = d.getCaseType() == null ? "" : d.getCaseType();

        // --- Parties
        String seller =
                party(ps, PartiePrenanteRole.SELLER, PartiePrenanteRole.OWNER)
                        .orElse(
                                caseType.startsWith("CRM_MANDATE")
                                                && !DealConversionService.UNNAMED_OWNER.equals(
                                                        d.getLeadName())
                                        ? d.getLeadName()
                                        : null);
        String buyer =
                party(ps, PartiePrenanteRole.BUYER)
                        .orElse(caseType.startsWith("CRM_LEAD_BUY") ? d.getLeadName() : null);
        String sellerText = orMissing(seller, "Nom du vendeur", missing);
        String buyerText = orMissing(buyer, "Nom de l'acquéreur", missing);
        if (buyer == null && accepted != null && accepted.getBuyerSummary() != null) {
            warnings.add(
                    "Acquéreur non inscrit au dossier ; l'offre acceptée le décrit ainsi : « "
                            + accepted.getBuyerSummary()
                            + " ». Ajoutez-le comme partie « Acquéreur ».");
        }
        missing.add("CIN et adresse du vendeur");
        missing.add("CIN et adresse de l'acquéreur");

        // --- Bien
        String type =
                property != null && notBlank(property.getPropertyType())
                        ? property.getPropertyType()
                        : annonce != null ? annonce.getCategory() : null;
        String address =
                property != null && notBlank(property.getAddress())
                        ? property.getAddress()
                        : annonce != null ? annonce.getAddress() : null;
        String district = property != null ? property.getDistrict() : null;
        String city =
                property != null && notBlank(property.getCity())
                        ? property.getCity()
                        : annonce != null ? annonce.getCity() : null;
        Double surface =
                property != null && property.getSurface() != null
                        ? property.getSurface()
                        : annonce != null ? annonce.getSurface() : null;
        String landTitle = property != null ? property.getLandTitleNumber() : null;

        // --- Prix
        BigDecimal price = null;
        if (accepted != null && accepted.getAmount() != null) {
            price = accepted.getAmount();
        }
        if (price == null && annonce != null && annonce.getPrice() != null) {
            price = annonce.getPrice();
            warnings.add(
                    "Aucune offre acceptée dans Atlas : le prix repris est le prix affiché de"
                            + " l'annonce, pas un prix convenu.");
        }

        List<Section> sections = new ArrayList<>();
        sections.add(
                new Section(
                        "Entre les soussignés",
                        List.of(
                                "Le vendeur : "
                                        + sellerText
                                        + ", titulaire de la CIN n° "
                                        + MISSING
                                        + ", demeurant "
                                        + MISSING
                                        + ".",
                                "L'acquéreur : "
                                        + buyerText
                                        + ", titulaire de la CIN n° "
                                        + MISSING
                                        + ", demeurant "
                                        + MISSING
                                        + ".",
                                "Par l'intermédiaire de "
                                        + organizations
                                                .findByOrgId(d.getOrgId())
                                                .map(o -> o.getDisplayName())
                                                .orElse(MISSING)
                                        + ", agence immobilière.")));

        List<String> bien = new ArrayList<>();
        bien.add(
                "Le vendeur vend à l'acquéreur, qui l'accepte, le bien suivant : "
                        + orMissing(type, "Type de bien", missing).toLowerCase(Locale.FRENCH)
                        + " situé "
                        + orMissing(join(address, district, city), "Adresse du bien", missing)
                        + ".");
        bien.add(
                "Superficie : "
                        + (surface != null
                                ? formatNumber(surface) + " m²"
                                : orMissing(null, "Superficie", missing))
                        + ".");
        bien.add(
                "Titre foncier n° "
                        + orMissing(landTitle, "Numéro du titre foncier", missing)
                        + ", tel qu'il résulte du certificat de propriété délivré par la"
                        + " conservation foncière.");
        bien.add(
                "Le bien est vendu libre de toute occupation, sauf mention contraire "
                        + MISSING
                        + ".");
        sections.add(new Section("Désignation du bien", bien));

        List<String> prix = new ArrayList<>();
        if (price != null) {
            long amount = price.setScale(0, RoundingMode.HALF_UP).longValueExact();
            prix.add(
                    "La vente est consentie et acceptée moyennant le prix de "
                            + money(amount)
                            + " ("
                            + MontantEnLettres.of(amount)
                            + " dirhams).");
            long depositAmount =
                    BigDecimal.valueOf(amount)
                            .multiply(BigDecimal.valueOf(deposit))
                            .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                            .longValueExact();
            if (deposit > 0) {
                prix.add(
                        "À la signature du présent compromis, l'acquéreur verse une avance de "
                                + money(depositAmount)
                                + " ("
                                + MontantEnLettres.of(depositAmount)
                                + " dirhams), soit "
                                + deposit
                                + " % du prix, par "
                                + MISSING
                                + ", consignée auprès de "
                                + MISSING
                                + ".");
                missing.add("Mode de paiement et dépositaire de l'avance");
            }
            prix.add(
                    "Le solde, soit "
                            + money(amount - depositAmount)
                            + " ("
                            + MontantEnLettres.of(amount - depositAmount)
                            + " dirhams), sera versé le jour de la signature de l'acte définitif.");
        } else {
            prix.add("La vente est consentie moyennant le prix de " + MISSING + " dirhams.");
            missing.add("Prix de vente");
        }
        sections.add(new Section("Prix et modalités de paiement", prix));

        List<ClosingConditionEntity> list =
                conditions.findByDossierIdOrderByPositionAscIdAsc(d.getId()).stream()
                        .filter(c -> !ClosingConditionEntity.WAIVED.equals(c.getStatus()))
                        .toList();
        List<String> cond = new ArrayList<>();
        cond.add("La présente vente est conclue sous les conditions suivantes :");
        LocalDate deed = null;
        if (list.isEmpty()) {
            warnings.add(
                    "Aucune condition suivie dans Atlas : la liste reprend les conditions"
                            + " usuelles, sans date. À adapter avec le notaire.");
            for (ClosingService.Template t : ClosingService.DEFAULTS) {
                if (!"DEED".equals(t.code())) {
                    cond.add("– " + t.label() + ", au plus tard le " + MISSING + ".");
                }
            }
            missing.add("Échéances des conditions suspensives");
        } else {
            for (ClosingConditionEntity c : list) {
                if ("DEED".equals(c.getCode())) {
                    deed = c.getDueDate();
                    continue;
                }
                cond.add(
                        "– "
                                + c.getLabel()
                                + " ("
                                + ClosingService.partyLabel(c.getParty())
                                + "), au plus tard le "
                                + (c.getDueDate() != null ? c.getDueDate().format(DATE) : MISSING)
                                + ".");
            }
        }
        cond.add(
                "Si une condition n'est pas réalisée dans le délai prévu, les parties conviennent"
                        + " de "
                        + MISSING
                        + " (restitution de l'avance, prorogation ou résolution).");
        missing.add("Conséquences de la non-réalisation d'une condition");
        sections.add(new Section("Conditions suspensives", cond));

        sections.add(
                new Section(
                        "Réalisation de la vente",
                        List.of(
                                "L'acte définitif sera reçu par "
                                        + MISSING
                                        + ", notaire ou adoul, au plus tard le "
                                        + (deed != null ? deed.format(DATE) : MISSING)
                                        + ".",
                                "Les frais d'acte, droits d'enregistrement et de conservation"
                                        + " foncière sont à la charge de "
                                        + MISSING
                                        + ".")));
        missing.add("Notaire ou adoul");
        if (deed == null) {
            missing.add("Date limite de l'acte définitif");
        }
        missing.add("Prise en charge des frais d'acte");

        // Conditions particulières validées par l'agent (écrites ou proposées par l'IA puis
        // relues).
        List<String> special =
                clauses.findByDossierIdOrderByPositionAscIdAsc(d.getId()).stream()
                        .map(CompromisClause::getText)
                        .toList();
        if (!special.isEmpty()) {
            sections.add(new Section("Conditions particulières", special));
            if (special.stream().anyMatch(t -> t.contains(MISSING))) {
                missing.add("Précisions des conditions particulières");
            }
        }

        BigDecimal agreed = price;
        String fees = mandate.map(m -> commission(m, agreed)).orElse(null);
        sections.add(
                new Section(
                        "Honoraires de l'agence",
                        List.of(
                                fees != null
                                        ? fees
                                        : "Les honoraires de l'agence s'élèvent à "
                                                + MISSING
                                                + ", à la charge de "
                                                + MISSING
                                                + ".")));
        if (fees == null) {
            missing.add("Honoraires de l'agence");
        }

        sections.add(
                new Section(
                        "Signatures",
                        List.of(
                                "Fait à "
                                        + orMissing(city, "Lieu de signature", missing)
                                        + ", le "
                                        + MISSING
                                        + ", en autant d'exemplaires que de parties.",
                                "Le vendeur (lu et approuvé) — L'acquéreur (lu et approuvé)")));
        missing.add("Date de signature");

        return new Draft(
                "Projet de compromis de vente",
                "Brouillon préparé par Atlas à partir du dossier. À faire relire et compléter par"
                        + " le notaire ou l'adoul avant toute signature : ce document n'est pas un"
                        + " conseil juridique.",
                sections,
                new ArrayList<>(missing),
                warnings);
    }

    /** Document HTML imprimable (Word l'ouvre aussi) ; tout le texte est échappé. */
    public static String html(Draft draft) {
        return html(draft, "");
    }

    /**
     * @param letterhead en-tête de l'agence ({@link
     *     com.example.backend.branding.AgencyLetterhead}), déjà échappé ; vide sans marque
     */
    public static String html(Draft draft, String letterhead) {
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html><html lang=\"fr\"><head><meta charset=\"utf-8\"><title>")
                .append(esc(draft.title()))
                .append("</title><style>")
                .append(
                        "body{font-family:Georgia,serif;max-width:720px;margin:40px auto;"
                                + "line-height:1.6;color:#1a1a1a}h1{font-size:22px}"
                                + "h2{font-size:16px;margin-top:28px}"
                                + ".notice{border:1px solid #b55126;padding:12px;color:#7a3012}"
                                + "mark{background:#fcefe6}"
                                + com.example.backend.branding.AgencyLetterhead.CSS)
                .append("</style></head><body>")
                .append(letterhead == null ? "" : letterhead)
                .append("<h1>")
                .append(esc(draft.title()))
                .append("</h1><p class=\"notice\">")
                .append(esc(draft.notice()))
                .append("</p>");
        for (Section s : draft.sections()) {
            h.append("<h2>").append(esc(s.heading())).append("</h2>");
            for (String p : s.paragraphs()) {
                h.append("<p>")
                        .append(esc(p).replace(esc(MISSING), "<mark>" + esc(MISSING) + "</mark>"))
                        .append("</p>");
            }
        }
        h.append("</body></html>");
        return h.toString();
    }

    private String commission(MandateEntity m, BigDecimal price) {
        if (m.getCommissionValue() == null || m.getCommissionKind() == null) {
            return null;
        }
        String payer =
                switch (m.getCommissionPayer() == null ? "" : m.getCommissionPayer()) {
                    case "BUYER" -> "de l'acquéreur";
                    case "SHARED" -> "du vendeur et de l'acquéreur, à parts égales";
                    default -> "du vendeur";
                };
        if ("PERCENT".equals(m.getCommissionKind())) {
            String amount =
                    price == null
                            ? ""
                            : ", soit "
                                    + money(
                                            price.multiply(m.getCommissionValue())
                                                    .divide(
                                                            BigDecimal.valueOf(100),
                                                            0,
                                                            RoundingMode.HALF_UP)
                                                    .longValueExact());
            return "Les honoraires de l'agence s'élèvent à "
                    + m.getCommissionValue().stripTrailingZeros().toPlainString().replace('.', ',')
                    + " % du prix"
                    + amount
                    + ", à la charge "
                    + payer
                    + ", conformément au mandat.";
        }
        return "Les honoraires de l'agence s'élèvent à "
                + money(m.getCommissionValue().setScale(0, RoundingMode.HALF_UP).longValueExact())
                + ", à la charge "
                + payer
                + ", conformément au mandat.";
    }

    private static Optional<String> party(
            List<PartiePrenanteEntity> ps, PartiePrenanteRole... roles) {
        for (PartiePrenanteRole role : roles) {
            for (PartiePrenanteEntity p : ps) {
                if (p.getRole() == role) {
                    String name =
                            notBlank(p.getName())
                                    ? p.getName()
                                    : join(p.getFirstName(), p.getLastName(), null);
                    if (notBlank(name)) {
                        return Optional.of(name);
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static String orMissing(String value, String field, Set<String> missing) {
        if (notBlank(value)) {
            return value.trim();
        }
        missing.add(field);
        return MISSING;
    }

    private static String join(String a, String b, String c) {
        List<String> parts = new ArrayList<>();
        for (String s : new String[] {a, b, c}) {
            if (notBlank(s) && parts.stream().noneMatch(p -> p.equalsIgnoreCase(s.trim()))) {
                parts.add(s.trim());
            }
        }
        return parts.isEmpty() ? null : String.join(", ", parts);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    static String money(long amount) {
        NumberFormat f = NumberFormat.getIntegerInstance(Locale.FRANCE);
        return f.format(amount).replace(' ', ' ') + " MAD";
    }

    private static String formatNumber(double v) {
        return v == Math.rint(v)
                ? String.valueOf((long) v)
                : String.valueOf(Math.round(v * 10) / 10.0).replace('.', ',');
    }

    private static String esc(String s) {
        return HtmlUtils.htmlEscape(s == null ? "" : s, "UTF-8");
    }
}
