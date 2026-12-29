package com.example.backend.integrations.mail;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Adresses et domaines « privés » d'un membre (EX-MEL-007, R-MEL-02) : médecin, famille, banque
 * personnelle. Un e-mail où l'un d'eux figure n'est jamais rattaché à un dossier. Propres au membre
 * : personne d'autre ne les lit.
 */
@Component
public class MailPrivateSenders {

    static final int MAX = 200;
    private static final Pattern ADDRESS =
            Pattern.compile("^[a-z0-9._%+'\\-]+@[a-z0-9.\\-]+\\.[a-z]{2,}$");
    private static final Pattern DOMAIN = Pattern.compile("^([a-z0-9\\-]+\\.)+[a-z]{2,}$");

    /** Règles d'un membre : adresses exactes et domaines (sous-domaines compris). */
    public record Rules(Set<String> addresses, Set<String> domains) {

        public boolean matches(String address) {
            if (address == null) return false;
            String a = address.toLowerCase(Locale.ROOT);
            if (addresses.contains(a)) return true;
            String d = MailText.domain(a);
            for (String domain : domains) {
                if (d.equals(domain) || d.endsWith("." + domain)) return true;
            }
            return false;
        }
    }

    private final JdbcTemplate jdbc;

    public MailPrivateSenders(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<String> list(String orgId, String userId) {
        return jdbc.queryForList(
                "SELECT address FROM integration_private_sender WHERE org_id = ? AND user_id = ?"
                        + " ORDER BY address",
                String.class,
                orgId,
                userId);
    }

    @Transactional(readOnly = true)
    public Rules rules(String orgId, String userId) {
        Set<String> addresses = new LinkedHashSet<>();
        Set<String> domains = new LinkedHashSet<>();
        for (String v : list(orgId, userId)) {
            if (v.contains("@")) addresses.add(v);
            else domains.add(v);
        }
        return new Rules(addresses, domains);
    }

    /** Remplace la liste du membre ; 400 pour une valeur qui n'est ni une adresse ni un domaine. */
    @Transactional
    public List<String> replace(String orgId, String userId, List<String> values) {
        Set<String> clean = new LinkedHashSet<>();
        for (String raw : values == null ? List.<String>of() : values) {
            String v = normalize(raw);
            if (v == null) continue;
            if (!ADDRESS.matcher(v).matches() && !DOMAIN.matcher(v).matches()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "PRIVATE_SENDER_INVALID: « "
                                + MailText.cut(raw.strip(), 80)
                                + " » n'est ni une adresse e-mail ni un domaine.");
            }
            clean.add(v);
        }
        if (clean.size() > MAX) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "PRIVATE_SENDER_TOO_MANY: " + MAX + " adresses ou domaines au plus.");
        }
        jdbc.update(
                "DELETE FROM integration_private_sender WHERE org_id = ? AND user_id = ?",
                orgId,
                userId);
        for (String v : clean) {
            jdbc.update(
                    "INSERT INTO integration_private_sender (org_id, user_id, address) VALUES (?, ?,"
                            + " ?)",
                    orgId,
                    userId,
                    v);
        }
        return new ArrayList<>(clean);
    }

    /** « @clinique.ma » et « Clinique.ma » donnent le domaine ; une adresse reste une adresse. */
    static String normalize(String raw) {
        if (raw == null) return null;
        String v = raw.strip().toLowerCase(Locale.ROOT);
        if (v.startsWith("@")) v = v.substring(1);
        return v.isEmpty() ? null : MailText.cut(v, 320);
    }
}
