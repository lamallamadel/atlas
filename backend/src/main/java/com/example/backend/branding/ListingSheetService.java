package com.example.backend.branding;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.mandate.PropertyListingService;
import com.example.backend.service.AnnonceMediaService;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fiche annonce imprimable (lot 4) : en-tête de l'agence, photos, prix, caractéristiques et
 * description. Document HTML autonome (photos importées et logo incorporés), à imprimer ou
 * enregistrer en PDF depuis le navigateur.
 */
@Service
public class ListingSheetService {

    private static final Logger log = LoggerFactory.getLogger(ListingSheetService.class);
    static final int MAX_PHOTOS = 3;
    private static final int MAX_PHOTO_BYTES = 5 * 1024 * 1024;

    private final AnnonceMediaService media;
    private final PropertyListingService listings;
    private final AgencyDocuments agencyDocuments;

    public ListingSheetService(
            AnnonceMediaService media,
            PropertyListingService listings,
            AgencyDocuments agencyDocuments) {
        this.media = media;
        this.listings = listings;
        this.agencyDocuments = agencyDocuments;
    }

    /** Fiche d'une annonce de l'agence courante ; 404 sinon. */
    @Transactional(readOnly = true)
    public String sheet(Long annonceId) {
        Annonce a = media.requireAnnonce(annonceId);
        Integer rooms = listings.listingInfo(List.of(a)).get(a.getId()).rooms();
        if (rooms == null && a.getMeta() != null) {
            rooms = number(a.getMeta().getOrDefault("rooms", a.getMeta().get("pieces")));
        }
        return html(a, rooms, photos(a), agencyDocuments.letterhead(a.getOrgId()), LocalDate.now());
    }

    /** Photos importées incorporées ; à défaut, les liens des photos d'origine. */
    private List<String> photos(Annonce a) {
        List<String> out = new ArrayList<>();
        for (Long id :
                media.uploadedPhotoIds(List.of(a.getId())).getOrDefault(a.getId(), List.of())) {
            if (out.size() >= MAX_PHOTOS) {
                break;
            }
            try {
                AnnonceMediaService.MediaContent c = media.openContent(a.getId(), id);
                try (InputStream in = c.stream()) {
                    byte[] bytes = in.readNBytes(MAX_PHOTO_BYTES + 1);
                    if (bytes.length <= MAX_PHOTO_BYTES) {
                        String type = c.contentType() == null ? "image/jpeg" : c.contentType();
                        out.add(
                                "data:"
                                        + type
                                        + ";base64,"
                                        + Base64.getEncoder().encodeToString(bytes));
                    }
                }
            } catch (IOException | RuntimeException e) {
                log.warn(
                        "Fiche annonce {} : photo {} illisible : {}",
                        a.getId(),
                        id,
                        e.getMessage());
            }
        }
        if (out.isEmpty() && a.getPhotos() != null) {
            a.getPhotos().stream()
                    .filter(u -> u != null && u.matches("(?i)^https://.*"))
                    .limit(MAX_PHOTOS)
                    .forEach(out::add);
        }
        return out;
    }

    static String html(
            Annonce a, Integer rooms, List<String> photos, String letterhead, LocalDate today) {
        String ref = "ATL-" + String.format("%06d", a.getId());
        boolean rent = a.getType() == AnnonceType.RENT || a.getType() == AnnonceType.SEASONAL;
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html><html lang=\"fr\"><head><meta charset=\"utf-8\"><title>")
                .append(esc(a.getTitle()))
                .append(" — ")
                .append(ref)
                .append("</title><style>")
                .append(
                        "@page{size:A4;margin:14mm}"
                                + "body{font-family:Arial,Helvetica,sans-serif;color:#1f1d1a;"
                                + "max-width:760px;margin:24px auto;line-height:1.5}"
                                + "h1{font-size:22px;margin:0 0 4px}"
                                + ".where{color:#57534c;margin:0 0 16px}"
                                + ".price{font-size:22px;font-weight:bold;margin:0 0 16px}"
                                + ".photos{display:grid;grid-template-columns:2fr 1fr;gap:8px;"
                                + "margin:0 0 20px}"
                                + ".photos img{width:100%;height:100%;max-height:300px;"
                                + "object-fit:cover;border-radius:4px}"
                                + ".photos img:first-child{grid-row:span 2}"
                                + ".photos.single{grid-template-columns:1fr}"
                                + "table{border-collapse:collapse;margin:0 0 20px}"
                                + "th{text-align:left;font-weight:normal;color:#57534c;"
                                + "padding:4px 24px 4px 0}td{padding:4px 0;font-weight:bold}"
                                + "h2{font-size:16px;margin:20px 0 8px}"
                                + "footer{margin-top:28px;padding-top:12px;border-top:1px solid #d9d4ca;"
                                + "font-size:12px;color:#57534c}"
                                + "@media print{body{margin:0}}")
                .append(AgencyLetterhead.CSS)
                .append("</style></head><body>")
                .append(letterhead == null ? "" : letterhead)
                .append("<h1>")
                .append(esc(a.getTitle()))
                .append("</h1>");
        String where = join(a.getAddress(), a.getCity());
        if (where != null) {
            h.append("<p class=\"where\">").append(esc(where)).append("</p>");
        }
        if (a.getPrice() != null) {
            h.append("<p class=\"price\">")
                    .append(esc(money(a.getPrice(), a.getCurrency())))
                    .append(rent ? " / mois" : "")
                    .append("</p>");
        }
        if (!photos.isEmpty()) {
            h.append("<div class=\"photos")
                    .append(photos.size() == 1 ? " single" : "")
                    .append("\">");
            for (int i = 0; i < photos.size(); i++) {
                h.append("<img src=\"")
                        .append(esc(photos.get(i)))
                        .append("\" alt=\"Photo ")
                        .append(i + 1)
                        .append("\">");
            }
            h.append("</div>");
        }
        h.append("<table>");
        row(h, "Transaction", rent ? "Location" : "Vente");
        row(h, "Type de bien", a.getCategory());
        if (a.getSurface() != null && a.getSurface() > 0) {
            row(h, "Surface", number(a.getSurface()) + " m²");
        }
        if (rooms != null && rooms > 0) {
            row(h, "Pièces", String.valueOf(rooms));
        }
        if (a.getBedrooms() != null) {
            row(h, "Chambres", String.valueOf(a.getBedrooms()));
        }
        if (a.getBathrooms() != null) {
            row(h, "Salles de bain", String.valueOf(a.getBathrooms()));
        }
        if (a.getFloor() != null) {
            row(
                    h,
                    "Étage",
                    a.getFloor() == 0
                            ? "Rez-de-chaussée"
                            : a.getFloor()
                                    + (a.getTotalFloors() != null
                                            ? " sur " + a.getTotalFloors()
                                            : ""));
        }
        if (a.getYearBuilt() != null) {
            row(h, "Construit en", String.valueOf(a.getYearBuilt()));
        }
        if (a.getFurnished() != null) {
            row(h, "Ameublement", a.getFurnished() ? "Meublé" : "Non meublé");
        }
        java.util.List<String> conditions =
                com.example.backend.dto.AnnonceConditions.sentences(a.getType(), a.getRulesJson());
        if (!conditions.isEmpty()) {
            row(h, "Conditions", String.join(" · ", conditions));
        }
        if (a.getFeatures() != null && !a.getFeatures().isEmpty()) {
            row(
                    h,
                    "Équipements",
                    String.join(
                            ", ",
                            com.example.backend.entity.enums.AnnonceFeature.brainLabels(
                                    a.getFeatures())));
        }
        if (!rent && a.getPrice() != null && a.getSurface() != null && a.getSurface() > 0) {
            BigDecimal perM2 =
                    a.getPrice()
                            .divide(
                                    BigDecimal.valueOf(a.getSurface()),
                                    0,
                                    java.math.RoundingMode.HALF_UP);
            row(h, "Prix au m²", money(perM2, a.getCurrency()));
        }
        row(h, "Référence", ref);
        h.append("</table>");
        if (a.getDescription() != null && !a.getDescription().isBlank()) {
            h.append("<h2>Description</h2>");
            for (String p : a.getDescription().strip().split("\\n\\s*\\n")) {
                h.append("<p>").append(esc(p.strip()).replace("\n", "<br>")).append("</p>");
            }
        }
        h.append("<footer>Fiche éditée le ")
                .append(today.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                .append(" · Document non contractuel</footer></body></html>");
        return h.toString();
    }

    private static void row(StringBuilder h, String label, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        h.append("<tr><th>")
                .append(esc(label))
                .append("</th><td>")
                .append(esc(value))
                .append("</td></tr>");
    }

    static String money(BigDecimal amount, String currency) {
        NumberFormat f = NumberFormat.getIntegerInstance(Locale.FRANCE);
        String code = currency == null || currency.isBlank() ? "MAD" : currency;
        return f.format(amount.setScale(0, java.math.RoundingMode.HALF_UP)) + " " + code;
    }

    private static String number(Double d) {
        return d == Math.rint(d)
                ? String.valueOf(d.longValue())
                : String.valueOf(d).replace('.', ',');
    }

    private static Integer number(Object o) {
        if (o instanceof Number n) {
            return n.intValue() > 0 ? n.intValue() : null;
        }
        try {
            int v = o == null ? 0 : Integer.parseInt(o.toString().trim());
            return v > 0 ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String join(String a, String b) {
        boolean hasA = a != null && !a.isBlank();
        boolean hasB = b != null && !b.isBlank();
        return hasA && hasB ? a + ", " + b : hasA ? a : hasB ? b : null;
    }

    private static String esc(String s) {
        return AgencyEmailLayout.esc(s);
    }
}
