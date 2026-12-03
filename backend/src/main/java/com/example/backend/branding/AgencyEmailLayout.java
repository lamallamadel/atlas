package com.example.backend.branding;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * E-mails aux clients à l'image de l'agence (lot 4) : logo en tête, coordonnées en pied. Le texte
 * reste celui du message ({@code body}, affiché dans le fil du dossier) ; la version HTML et la
 * version texte signée s'y ajoutent pour l'envoi. Couleurs neutres : seul le logo change.
 */
@Component
public class AgencyEmailLayout {

    private static final Pattern URL = Pattern.compile("https?://[^\\s<]+[^\\s<.,;:!?)»]");

    private final AgencyBrandService brands;

    public AgencyEmailLayout(AgencyBrandService brands) {
        this.brands = brands;
    }

    /** Contenu d'un e-mail client : {@code body}, plus {@code textBody} et {@code htmlBody}. */
    public Map<String, Object> payload(String orgId, String text) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("body", text);
        AgencyBrand brand;
        try {
            brand = brands.brand(orgId).orElse(null);
        } catch (RuntimeException e) {
            // Sans marque lisible, le message part tout de même, en texte simple.
            brand = null;
        }
        if (brand == null) {
            payload.put("textBody", text);
            payload.put("htmlBody", html(null, null, null, text));
            return payload;
        }
        payload.put("textBody", text + "\n\n-- \n" + String.join("\n", signature(brand)));
        payload.put(
                "htmlBody",
                html(brand, brands.absoluteLogoUrl(brand), brands.absolutePageUrl(brand), text));
        return payload;
    }

    /** Nom, adresse, téléphone, e-mail, site : seulement ce que l'agence a renseigné. */
    static List<String> signature(AgencyBrand b) {
        List<String> lines = new ArrayList<>();
        lines.add(b.name());
        if (b.location() != null) {
            lines.add(b.location());
        }
        if (b.phone() != null) {
            lines.add(b.phone());
        }
        if (b.email() != null) {
            lines.add(b.email());
        }
        if (b.website() != null) {
            lines.add(b.website());
        }
        return lines;
    }

    static String html(AgencyBrand b, String logoUrl, String pageUrl, String text) {
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html><html lang=\"fr\"><head><meta charset=\"utf-8\">")
                .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
                .append("</head><body style=\"margin:0;padding:0;background:#f4f2ee;\">")
                .append(
                        "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\""
                                + " style=\"background:#f4f2ee;\"><tr><td align=\"center\""
                                + " style=\"padding:24px 12px;\">")
                .append(
                        "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\""
                                + " style=\"max-width:560px;background:#ffffff;border:1px solid #e3ded5;"
                                + "border-radius:8px;font-family:Arial,Helvetica,sans-serif;"
                                + "color:#1f1d1a;\">");
        if (b != null) {
            h.append("<tr><td style=\"padding:20px 28px;border-bottom:1px solid #e3ded5;\">");
            if (logoUrl != null) {
                h.append("<img src=\"")
                        .append(esc(logoUrl))
                        .append("\" alt=\"")
                        .append(esc(b.name()))
                        .append("\" height=\"48\" style=\"display:block;height:48px;width:auto;")
                        .append("max-width:220px;border:0;\">");
            } else {
                h.append("<div style=\"font-size:18px;font-weight:bold;\">")
                        .append(esc(b.name()))
                        .append("</div>");
            }
            h.append("</td></tr>");
        }
        h.append("<tr><td style=\"padding:24px 28px;font-size:15px;line-height:1.6;\">");
        for (String paragraph : text.split("\\n\\s*\\n")) {
            h.append("<p style=\"margin:0 0 14px;\">")
                    .append(linkify(esc(paragraph.strip())).replace("\n", "<br>"))
                    .append("</p>");
        }
        h.append("</td></tr>");
        if (b != null) {
            h.append(
                    "<tr><td style=\"padding:16px 28px 20px;border-top:1px solid #e3ded5;"
                            + "font-size:13px;line-height:1.6;color:#57534c;\">");
            h.append("<strong style=\"color:#1f1d1a;\">").append(esc(b.name())).append("</strong>");
            if (b.location() != null) {
                h.append("<br>").append(esc(b.location()));
            }
            if (b.phone() != null) {
                h.append("<br><a href=\"tel:")
                        .append(esc(b.phone().replaceAll("[^+0-9]", "")))
                        .append("\" style=\"color:#57534c;\">")
                        .append(esc(b.phone()))
                        .append("</a>");
            }
            if (b.email() != null) {
                h.append("<br><a href=\"mailto:")
                        .append(esc(b.email()))
                        .append("\" style=\"color:#57534c;\">")
                        .append(esc(b.email()))
                        .append("</a>");
            }
            if (b.website() != null) {
                h.append("<br><a href=\"")
                        .append(esc(b.website()))
                        .append("\" style=\"color:#57534c;\">")
                        .append(esc(b.website().replaceFirst("(?i)^https?://", "")))
                        .append("</a>");
            }
            if (pageUrl != null) {
                h.append("<br><a href=\"")
                        .append(esc(pageUrl))
                        .append("\" style=\"color:#57534c;\">Voir les annonces de l'agence</a>");
            }
            h.append("</td></tr>");
        }
        h.append("</table>")
                .append(
                        "<p style=\"font-family:Arial,Helvetica,sans-serif;font-size:12px;"
                                + "color:#6b665d;margin:12px 0 0;\">Envoyé avec Atlas Immobilier</p>")
                .append("</td></tr></table></body></html>");
        return h.toString();
    }

    /** Adresses du texte (déjà échappé) rendues cliquables. */
    static String linkify(String escaped) {
        Matcher m = URL.matcher(escaped);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String url = m.group();
            m.appendReplacement(
                    out,
                    Matcher.quoteReplacement(
                            "<a href=\"" + url + "\" style=\"color:#1f1d1a;\">" + url + "</a>"));
        }
        m.appendTail(out);
        return out.toString();
    }

    static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
