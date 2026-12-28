package com.example.backend.mandate;

import com.example.backend.entity.MandateDocumentEntity;
import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.MandateProposalEntity;
import com.example.backend.entity.MandateSignatureEntity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.repository.MandateDocumentRepository;
import com.example.backend.repository.MandateProposalRepository;
import com.example.backend.repository.MandateSignatureRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.PropertyRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

/**
 * Document du mandat (spec 13, UC-P7 étape 4), généré depuis le modèle {@link #TEMPLATE_VERSION}
 * avec les données du mandat, de la proposition acceptée, du bien et des deux parties.
 *
 * <p>Le document est figé à sa première génération : son empreinte SHA-256 est ce que chaque partie
 * approuve en signant. Rien n'est inventé : une donnée absente reste « [à compléter] ».
 *
 * <p>Le texte des clauses est un <strong>modèle à faire valider par un juriste</strong>. Tant que
 * {@code atlas.mandate.document.template-validated} n'est pas {@code true}, le document l'affiche
 * en tête, et la signature en ligne est refusée (sauf réglage de démonstration, voir {@link
 * MandateSignatureService}).
 */
@Service
public class MandateDocumentService {

    /** Version du texte des clauses ; à changer à chaque modification du modèle. */
    public static final String TEMPLATE_VERSION = "MANDAT-2026-12-v1";

    public static final String MISSING = "[à compléter]";

    static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");
    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);
    static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("d MMMM yyyy 'à' HH:mm:ss", Locale.FRENCH);

    static final Map<String, String> SERVICE_LABELS =
            Map.of(
                    "ESTIMATION", "estimation du bien",
                    "PHOTOS", "photographies professionnelles",
                    "VISITS", "organisation et conduite des visites",
                    "NEGOTIATION", "négociation avec les acquéreurs",
                    "LEGAL", "accompagnement juridique jusqu'à l'acte",
                    "TENANT_SELECTION", "sélection du locataire",
                    "RENT_MANAGEMENT", "gestion locative");

    private final MandateDocumentRepository documents;
    private final MandateSignatureRepository signatures;
    private final MandateProposalRepository proposals;
    private final PropertyRepository properties;
    private final OrganizationRepository organizations;
    private final OrgScope orgScope;
    private final boolean templateValidated;

    public MandateDocumentService(
            MandateDocumentRepository documents,
            MandateSignatureRepository signatures,
            MandateProposalRepository proposals,
            PropertyRepository properties,
            OrganizationRepository organizations,
            OrgScope orgScope,
            @Value("${atlas.mandate.document.template-validated:false}")
                    boolean templateValidated) {
        this.documents = documents;
        this.signatures = signatures;
        this.proposals = proposals;
        this.properties = properties;
        this.organizations = organizations;
        this.orgScope = orgScope;
        this.templateValidated = templateValidated;
    }

    public boolean templateValidated() {
        return templateValidated;
    }

    /**
     * Document du mandat, généré à la première demande puis figé. L'appelant a déjà vérifié que
     * l'utilisateur est partie au mandat. Établi sans le RC ou l'ICE de l'agence, il est refait dès
     * qu'ils sont connus, tant que personne n'a signé.
     */
    public MandateDocumentEntity documentFor(MandateEntity m) {
        MandateDocumentEntity d = documents.findByMandateId(m.getId()).orElse(null);
        if (d != null
                && lacksAgencyIdentity(d)
                && agencyIdentified(m)
                && signatures.findByDocumentIdOrderBySignedAtAsc(d.getId()).isEmpty()) {
            documents.delete(d);
            documents.flush();
            d = null;
        }
        return d != null ? d : generate(m);
    }

    /** Le RC et l'ICE de l'agence sont connus : sans eux, le mandat n'identifie pas l'agence. */
    public boolean agencyIdentified(MandateEntity m) {
        return organizations
                .findByOrgId(m.getAgencyOrgId())
                .filter(
                        a ->
                                rcNumber(a.getVerificationRc()) != null
                                        && !MISSING.equals(value(a.getVerificationIce())))
                .isPresent();
    }

    /** Le numéro sans son « RC » de tête ; null s'il ne contient aucun chiffre. */
    static String rcNumber(String rc) {
        String number = rc == null ? "" : rc.replaceFirst("(?i)^\\s*RC\\b[\\s:.]*", "").trim();
        return number.chars().anyMatch(Character::isDigit) ? number : null;
    }

    /** Document établi alors que le RC ou l'ICE manquait. */
    static boolean lacksAgencyIdentity(MandateDocumentEntity d) {
        String blank = "<mark>" + esc(MISSING) + "</mark>";
        return d.getContentHtml().contains(", RC " + blank)
                || d.getContentHtml().contains(", ICE " + blank);
    }

    private MandateDocumentEntity generate(MandateEntity m) {
        Draft draft = draft(m);
        String html = html(draft, templateValidated);
        MandateDocumentEntity d = new MandateDocumentEntity();
        d.setMandateId(m.getId());
        d.setTemplateVersion(TEMPLATE_VERSION);
        d.setTemplateValidated(templateValidated);
        d.setContentHtml(html);
        d.setContentSha256(sha256(html));
        d.setCreatedAt(LocalDateTime.now());
        try {
            return documents.saveAndFlush(d);
        } catch (DataIntegrityViolationException race) {
            // Deux lectures simultanées : le premier document enregistré fait foi.
            return documents.findByMandateId(m.getId()).orElseThrow(() -> race);
        }
    }

    // ---------------------------------------------------------------- contenu

    public record Section(String heading, List<String> paragraphs) {}

    public record Draft(String title, String reference, List<Section> sections) {}

    Draft draft(MandateEntity m) {
        MandateProposalEntity p = proposals.findById(m.getProposalId()).orElse(null);
        PropertyEntity property =
                orgScope.unfiltered(() -> properties.findById(m.getPropertyId())).orElse(null);
        OrganizationEntity owner = organizations.findByOrgId(m.getOwnerOrgId()).orElse(null);
        OrganizationEntity agency = organizations.findByOrgId(m.getAgencyOrgId()).orElse(null);
        boolean rent = property != null && "RENT".equalsIgnoreCase(property.getTransactionType());
        boolean exclusive = MandateEntity.EXCLUSIVE.equals(m.getMandateType());

        String title =
                (rent ? "Mandat de location " : "Mandat de vente ")
                        + (exclusive ? "exclusif" : "simple");
        String reference =
                "Mandat n° "
                        + m.getId()
                        + " · document établi le "
                        + DATE.format(LocalDateTime.now())
                        + " · modèle "
                        + TEMPLATE_VERSION;

        List<Section> sections = new ArrayList<>();

        String ownerName = value(owner == null ? null : owner.getDisplayName());
        String ownerPhone = value(owner == null ? null : owner.getOwnerPhone());
        sections.add(
                new Section(
                        "Entre les soussignés",
                        List.of(
                                ownerName
                                        + ", joignable au "
                                        + ownerPhone
                                        + " (numéro vérifié par code sur Atlas Immobilier),"
                                        + " ci-après « le propriétaire » ;",
                                agencyIdentity(agency, p) + ", ci-après « l'agence ».")));

        List<String> bien = new ArrayList<>();
        if (property == null) {
            bien.add("Bien : " + MISSING);
        } else {
            bien.add(
                    "Nature : "
                            + value(property.getPropertyType())
                            + (property.getSurface() != null
                                    ? ", " + number(property.getSurface()) + " m²"
                                    : "")
                            + (property.getRooms() != null
                                    ? ", " + property.getRooms() + " pièce(s)"
                                    : "")
                            + ".");
            bien.add(
                    "Adresse : "
                            + value(property.getAddress())
                            + ", quartier "
                            + value(property.getDistrict())
                            + ", "
                            + value(property.getCity())
                            + ".");
            bien.add("Titre foncier : " + value(property.getLandTitleNumber()) + ".");
            if (property.getExpectedPrice() != null) {
                bien.add(
                        (rent ? "Loyer mensuel souhaité" : "Prix souhaité")
                                + " par le propriétaire : "
                                + money(property.getExpectedPrice())
                                + ". Le prix de présentation est fixé d'un commun accord ; il"
                                + " ne vaut pas offre.");
            }
        }
        sections.add(new Section("Article 1 · Le bien", bien));

        sections.add(
                new Section(
                        "Article 2 · Objet du mandat",
                        List.of(
                                "Le propriétaire charge l'agence de rechercher "
                                        + (rent ? "un locataire" : "un acquéreur")
                                        + " pour le bien et de le présenter au propriétaire.",
                                "Ce mandat ne donne pas à l'agence le pouvoir de signer "
                                        + (rent ? "le bail" : "la vente")
                                        + ", une promesse, ni aucun autre acte au nom du"
                                        + " propriétaire, ni d'encaisser des fonds pour son"
                                        + " compte. Ce n'est pas une procuration au sens de la loi"
                                        + " n° 31-18.")));

        sections.add(
                new Section(
                        "Article 3 · Nature du mandat",
                        List.of(
                                exclusive
                                        ? "Mandat exclusif : pendant sa durée, le propriétaire ne"
                                                + " confie pas le bien à une autre agence."
                                                + " L'annonce publiée par le propriétaire sur"
                                                + " Atlas Immobilier est suspendue tant que le"
                                                + " mandat est en cours."
                                        : "Mandat simple : le propriétaire peut confier le bien à"
                                                + " d'autres agences et le "
                                                + (rent ? "louer" : "vendre")
                                                + " lui-même. Il en informe l'agence sans"
                                                + " délai.")));

        sections.add(
                new Section(
                        "Article 4 · Durée",
                        List.of(
                                "Le mandat est conclu pour "
                                        + m.getDurationMonths()
                                        + " mois à compter de sa signature par les deux parties."
                                        + " Il prend fin à son échéance sans reconduction"
                                        + " tacite ; un renouvellement demande l'accord des deux"
                                        + " parties.")));

        sections.add(new Section("Article 5 · Rémunération de l'agence", commission(m, rent)));

        List<String> services = new ArrayList<>();
        List<String> codes = AgencyDirectoryService.split(p == null ? null : p.getServices());
        if (codes.isEmpty()) {
            services.add(
                    "L'agence assure la commercialisation du bien selon les usages de la"
                            + " profession.");
        } else {
            services.add(
                    "L'agence s'engage à fournir les services suivants : "
                            + String.join(
                                    ", ",
                                    codes.stream()
                                            .map(c -> SERVICE_LABELS.getOrDefault(c, c))
                                            .toList())
                            + ".");
        }
        if (p != null && p.getEstimateMin() != null && p.getEstimateMax() != null) {
            services.add(
                    "Estimation donnée par l'agence dans sa proposition : entre "
                            + money(p.getEstimateMin())
                            + " et "
                            + money(p.getEstimateMax())
                            + ". Elle n'engage pas l'agence sur le prix obtenu.");
        }
        services.add(
                "L'agence tient le propriétaire informé sur Atlas Immobilier des visites et"
                        + " transmet toute offre reçue. Elle ne publie jamais l'adresse précise du"
                        + " bien.");
        sections.add(new Section("Article 6 · Engagements de l'agence", services));

        sections.add(
                new Section(
                        "Article 7 · Engagements du propriétaire",
                        List.of(
                                "Le propriétaire déclare avoir qualité pour "
                                        + (rent ? "louer" : "vendre")
                                        + " le bien et donne des informations exactes à son sujet."
                                        + " Il informe l'agence de tout événement qui modifie la"
                                        + " commercialisation (vente, location, retrait).")));

        sections.add(
                new Section(
                        "Article 8 · Fin du mandat",
                        List.of(
                                "Le mandat prend fin à son échéance, à la conclusion de "
                                        + (rent ? "la location" : "la vente")
                                        + ", ou par la décision motivée de l'une des parties,"
                                        + " enregistrée sur Atlas Immobilier. Les annonces de"
                                        + " l'agence pour ce mandat sont alors retirées.")));

        sections.add(
                new Section(
                        "Article 9 · Données personnelles",
                        List.of(
                                "Le propriétaire a accepté que ses coordonnées et l'adresse du"
                                        + " bien soient transmises à l'agence pour l'exécution du"
                                        + " mandat. L'agence les traite pour ce seul objet,"
                                        + " conformément à la loi n° 09-08.")));

        sections.add(
                new Section(
                        "Article 10 · Signature",
                        List.of(
                                "Le présent mandat est établi sur Atlas Immobilier. Il peut être"
                                        + " signé sur papier ou en ligne. En ligne, chaque partie"
                                        + " approuve ce document, identifié par son empreinte"
                                        + " numérique, au moyen d'un code à usage unique ou de"
                                        + " son compte authentifié ; les preuves de signature"
                                        + " sont annexées au document signé.")));

        return new Draft(title, reference, sections);
    }

    private static String agencyIdentity(OrganizationEntity agency, MandateProposalEntity p) {
        if (agency == null) {
            return "L'agence " + MISSING;
        }
        StringBuilder s = new StringBuilder(value(agency.getDisplayName()));
        s.append(", RC ").append(value(rcNumber(agency.getVerificationRc())));
        s.append(", ICE ").append(value(agency.getVerificationIce()));
        if (agency.getAddressLine() != null && !agency.getAddressLine().isBlank()) {
            s.append(", ").append(agency.getAddressLine());
            if (agency.getCity() != null && !agency.getCity().isBlank()) {
                s.append(", ").append(agency.getCity());
            }
        }
        if (p != null && p.getAgentName() != null && !p.getAgentName().isBlank()) {
            s.append(", représentée par ").append(p.getAgentName());
        }
        return s.toString();
    }

    private static List<String> commission(MandateEntity m, boolean rent) {
        String payer =
                switch (m.getCommissionPayer() == null ? "" : m.getCommissionPayer()) {
                    case "BUYER" -> rent ? "du locataire" : "de l'acquéreur";
                    case "SHARED" ->
                            rent
                                    ? "du propriétaire et du locataire, à parts égales"
                                    : "du vendeur et de l'acquéreur, à parts égales";
                    default -> rent ? "du propriétaire" : "du vendeur";
                };
        String amount;
        if (m.getCommissionValue() == null) {
            amount = MISSING;
        } else if ("PERCENT".equals(m.getCommissionKind())) {
            amount =
                    m.getCommissionValue().stripTrailingZeros().toPlainString().replace('.', ',')
                            + " % "
                            + (rent ? "du loyer annuel" : "du prix de vente effectif");
        } else {
            amount = "un forfait de " + money(m.getCommissionValue());
        }
        return List.of(
                "La rémunération de l'agence est de " + amount + ", à la charge " + payer + ".",
                "Elle n'est due que si "
                        + (rent ? "la location est conclue" : "la vente est conclue")
                        + " avec "
                        + (rent ? "un locataire" : "un acquéreur")
                        + " présenté par l'agence pendant la durée du mandat, et elle est"
                        + " exigible à la signature "
                        + (rent ? "du bail" : "de l'acte de vente")
                        + ".");
    }

    // ---------------------------------------------------------------- rendu

    static final String CSS =
            "body{font-family:Georgia,serif;max-width:720px;margin:40px auto;line-height:1.6;"
                    + "color:#1a1a1a}h1{font-size:22px;margin-bottom:4px}"
                    + "h2{font-size:16px;margin-top:28px}.ref{color:#555;font-size:13px}"
                    + ".notice{border:1px solid #b55126;padding:12px;color:#7a3012}"
                    + "mark{background:#fcefe6}table{border-collapse:collapse;width:100%}"
                    + "td,th{border:1px solid #ccc;padding:6px;text-align:left;font-size:13px;"
                    + "vertical-align:top}.hash{font-family:monospace;word-break:break-all}";

    /** Document HTML imprimable ; tout le texte est échappé. */
    static String html(Draft draft, boolean validated) {
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html><html lang=\"fr\"><head><meta charset=\"utf-8\"><title>")
                .append(esc(draft.title()))
                .append("</title><style>")
                .append(CSS)
                .append("</style></head><body><h1>")
                .append(esc(draft.title()))
                .append("</h1><p class=\"ref\">")
                .append(esc(draft.reference()))
                .append("</p>");
        if (!validated) {
            h.append("<p class=\"notice\">")
                    .append(
                            esc(
                                    "Modèle en attente de validation par un juriste. Ce document"
                                            + " ne doit pas servir de mandat définitif avant cette"
                                            + " validation."))
                    .append("</p>");
        }
        for (Section s : draft.sections()) {
            h.append("<h2>").append(esc(s.heading())).append("</h2>");
            for (String p : s.paragraphs()) {
                h.append("<p>")
                        .append(esc(p).replace(esc(MISSING), "<mark>" + esc(MISSING) + "</mark>"))
                        .append("</p>");
            }
        }
        h.append("<!--ANNEXE-->");
        h.append("</body></html>");
        return h.toString();
    }

    /**
     * Document signé : le document approuvé, suivi de l'annexe des preuves. Le texte du mandat est
     * repris tel quel (l'empreinte du document approuvé figure dans l'annexe).
     */
    static String signedHtml(MandateDocumentEntity d, List<MandateSignatureEntity> signatures) {
        StringBuilder a = new StringBuilder();
        a.append("<h2>Annexe · Preuves de signature électronique</h2>")
                .append("<p>Empreinte SHA-256 du document approuvé : <span class=\"hash\">")
                .append(esc(d.getContentSha256()))
                .append("</span><br>Modèle : ")
                .append(esc(d.getTemplateVersion()))
                .append(d.isTemplateValidated() ? " (validé)" : " (non validé par un juriste)")
                .append("</p><table><tr><th>Partie</th><th>Signataire</th><th>Méthode</th>")
                .append("<th>Date (heure de Casablanca)</th><th>Empreinte approuvée</th></tr>");
        for (MandateSignatureEntity s : signatures) {
            a.append("<tr><td>")
                    .append(
                            esc(
                                    MandateSignatureEntity.ROLE_OWNER.equals(s.getSignerRole())
                                            ? "Propriétaire"
                                            : "Agence"))
                    .append("</td><td>")
                    .append(esc(value(s.getSignerName())))
                    .append(
                            s.getSignerPhoneMasked() != null
                                    ? "<br>" + esc(s.getSignerPhoneMasked())
                                    : "")
                    .append("</td><td>")
                    .append(esc(MandateSignatureService.methodLabel(s)))
                    .append("</td><td>")
                    .append(
                            esc(
                                    DATE_TIME.format(
                                            s.getSignedAt()
                                                    .atZone(ZoneId.systemDefault())
                                                    .withZoneSameInstant(ZONE))))
                    .append("</td><td class=\"hash\">")
                    .append(esc(s.getDocumentSha256()))
                    .append("</td></tr>");
        }
        a.append("</table><p>")
                .append(
                        esc(
                                "Signature électronique simple au sens de la loi n° 43-20 :"
                                        + " elle identifie le signataire et exprime son"
                                        + " consentement. Ce n'est pas une signature"
                                        + " électronique qualifiée."))
                .append("</p>");
        return d.getContentHtml().replace("<!--ANNEXE-->", a.toString());
    }

    // ---------------------------------------------------------------- outils

    public static String sha256(String content) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String value(String s) {
        return s == null || s.isBlank() ? MISSING : s.trim();
    }

    static String money(BigDecimal amount) {
        NumberFormat f = NumberFormat.getIntegerInstance(Locale.FRANCE);
        return f.format(amount.setScale(0, java.math.RoundingMode.HALF_UP))
                        .replace('\u202f', ' ')
                        .replace('\u00a0', ' ')
                + " MAD";
    }

    private static String number(double v) {
        return v == Math.rint(v)
                ? String.valueOf((long) v)
                : String.valueOf(Math.round(v * 10) / 10.0).replace('.', ',');
    }

    private static String esc(String s) {
        return HtmlUtils.htmlEscape(s == null ? "" : s, "UTF-8");
    }
}
