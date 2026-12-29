package com.example.backend.integrations.mail;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adresses et texte des e-mails : adresses lues dans les en-têtes, HTML ramené à du texte (rien du
 * HTML n'est gardé ni affiché, donc ni script ni image distante), longueurs bornées.
 */
final class MailText {

    private static final Pattern ADDRESS =
            Pattern.compile("[A-Za-z0-9._%+'\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}");
    private static final Pattern MESSAGE_ID = Pattern.compile("<[^<>\\s]+>");
    private static final Pattern DROP =
            Pattern.compile("(?is)<(script|style|head|title)[^>]*>.*?</\\1\\s*>|<!--.*?-->");
    private static final Pattern BREAK =
            Pattern.compile("(?i)<\\s*(br|/p|/div|/li|/tr|/h[1-6])\\s*/?>");
    private static final Pattern TAG = Pattern.compile("<[^>]*>");

    /** Texte d'un e-mail gardé dans Atlas : au plus 50 000 caractères. */
    static final int MAX_TEXT = 50_000;

    private MailText() {}

    /** Adresses d'un en-tête (« Nom <a@b.ma>, c@d.ma »), en minuscules, sans doublon. */
    static List<String> addresses(String header) {
        Set<String> out = new LinkedHashSet<>();
        if (header != null) {
            Matcher m = ADDRESS.matcher(header);
            while (m.find()) {
                out.add(m.group().toLowerCase(Locale.ROOT));
            }
        }
        return new ArrayList<>(out);
    }

    static String address(String header) {
        List<String> all = addresses(header);
        return all.isEmpty() ? null : all.get(0);
    }

    /** Message-ID cités dans In-Reply-To et References. */
    static List<String> messageIds(String... headers) {
        Set<String> out = new LinkedHashSet<>();
        for (String h : headers) {
            if (h == null) continue;
            Matcher m = MESSAGE_ID.matcher(h);
            while (m.find()) {
                out.add(m.group());
            }
        }
        return new ArrayList<>(out);
    }

    /** HTML ramené à du texte lisible. */
    static String fromHtml(String html) {
        if (html == null) return null;
        String s = DROP.matcher(html).replaceAll(" ");
        s = BREAK.matcher(s).replaceAll("\n");
        s = TAG.matcher(s).replaceAll("");
        s =
                s.replace("&nbsp;", " ")
                        .replace("&lt;", "<")
                        .replace("&gt;", ">")
                        .replace("&quot;", "\"")
                        .replace("&#39;", "'")
                        .replace("&apos;", "'")
                        .replace("&amp;", "&");
        return tidy(s);
    }

    static String tidy(String s) {
        if (s == null) return null;
        String t = s.replace("\r\n", "\n").replaceAll("[ \\t\\x0B\\f]+", " ");
        t = t.replaceAll(" *\n *", "\n").replaceAll("\n{3,}", "\n\n").strip();
        return t.isEmpty() ? null : t;
    }

    static String cut(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

    static String join(List<String> values, int max) {
        if (values == null || values.isEmpty()) return null;
        return cut(String.join(", ", values), max);
    }

    /** Domaine d'une adresse. */
    static String domain(String address) {
        int at = address == null ? -1 : address.lastIndexOf('@');
        return at < 0 ? "" : address.substring(at + 1);
    }
}
