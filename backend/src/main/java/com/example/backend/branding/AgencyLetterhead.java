package com.example.backend.branding;

/**
 * En-tête des documents imprimables de l'agence (projet de compromis, fiche annonce) : logo
 * incorporé, nom et coordonnées. Le document reste autonome : il s'ouvre et s'imprime hors ligne.
 */
public final class AgencyLetterhead {

    /** Styles de l'en-tête, à ajouter à la feuille du document. */
    public static final String CSS =
            ".letterhead{display:flex;align-items:center;justify-content:space-between;gap:24px;"
                    + "padding-bottom:16px;margin-bottom:28px;border-bottom:1px solid #d9d4ca;"
                    + "font-family:Arial,Helvetica,sans-serif}"
                    + ".letterhead img{max-height:56px;max-width:220px;width:auto}"
                    + ".letterhead .lh-name{font-size:18px;font-weight:bold}"
                    + ".letterhead .lh-contact{font-size:12px;line-height:1.5;color:#57534c;"
                    + "text-align:right}";

    private AgencyLetterhead() {}

    /** En-tête HTML ; chaîne vide sans marque. */
    public static String html(AgencyBrand b, String logoDataUri) {
        if (b == null) {
            return "";
        }
        StringBuilder h = new StringBuilder("<header class=\"letterhead\"><div>");
        if (logoDataUri != null) {
            h.append("<img src=\"")
                    .append(AgencyEmailLayout.esc(logoDataUri))
                    .append("\" alt=\"")
                    .append(AgencyEmailLayout.esc(b.name()))
                    .append("\">");
        } else {
            h.append("<div class=\"lh-name\">")
                    .append(AgencyEmailLayout.esc(b.name()))
                    .append("</div>");
        }
        h.append("</div><div class=\"lh-contact\">");
        if (logoDataUri != null) {
            h.append("<strong>").append(AgencyEmailLayout.esc(b.name())).append("</strong><br>");
        }
        String sep = "";
        for (String line :
                new String[] {b.location(), b.phone(), b.email(), stripScheme(b.website())}) {
            if (line != null) {
                h.append(sep).append(AgencyEmailLayout.esc(line));
                sep = "<br>";
            }
        }
        return h.append("</div></header>").toString();
    }

    private static String stripScheme(String url) {
        return url == null ? null : url.replaceFirst("(?i)^https?://", "");
    }
}
