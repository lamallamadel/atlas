package com.example.backend.security;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Table;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Insère, dans chaque table d'une entité sans filtre d'agence, une ligne de l'agence A dont les
 * textes portent la marque du balayage. Les colonnes sont lues dans {@code information_schema} :
 * une nouvelle colonne obligatoire n'oblige pas à retoucher le test.
 */
final class MarkedRows {

    /** Valeurs imposées quand la colonne a une contrainte (énumération) ou un sens précis. */
    private static final Map<String, Object> FIXED = new LinkedHashMap<>();

    static {
        FIXED.put("status", "ACTIVE");
        FIXED.put("channel", "EMAIL");
        FIXED.put("direction", "INBOUND");
        FIXED.put("sender_type", "CLIENT");
        FIXED.put("visibility", "INTERNAL");
        FIXED.put("type", "NOTE");
        FIXED.put("currency", "MAD");
        FIXED.put("locale", "fr");
    }

    private final JdbcTemplate jdbc;
    private final EntityManager entityManager;
    private final String orgId;
    private final String mark;
    private final Map<String, Long> references;

    MarkedRows(
            JdbcTemplate jdbc,
            EntityManager entityManager,
            String orgId,
            String mark,
            Map<String, Long> references) {
        this.jdbc = jdbc;
        this.entityManager = entityManager;
        this.orgId = orgId;
        this.mark = mark;
        this.references = references;
    }

    /** Tables des entités sans filtre d'agence, de la sorte donnée. */
    List<String> tablesOf(UnfilteredEntities.Kind... kinds) {
        List<UnfilteredEntities.Kind> wanted = List.of(kinds);
        List<String> tables = new ArrayList<>();
        entityManager.getMetamodel().getEntities().stream()
                .map(e -> e.getJavaType())
                .forEach(
                        type -> {
                            UnfilteredEntities.Entry entry =
                                    UnfilteredEntities.REGISTRY.get(type.getSimpleName());
                            Table table = type.getAnnotation(Table.class);
                            if (entry != null && table != null && wanted.contains(entry.kind())) {
                                tables.add(table.name().toLowerCase(Locale.ROOT));
                            }
                        });
        tables.sort(String::compareTo);
        return tables;
    }

    private final Map<String, Long> seeded = new LinkedHashMap<>();

    /** Ligne existante de l'agence A à utiliser comme parent. */
    MarkedRows known(String table, Long id) {
        seeded.put(table, id);
        return this;
    }

    /** Lignes déjà insérées, par table (parents compris). */
    Map<String, Long> seeded() {
        return seeded;
    }

    /** Clés étrangères de la table : colonne → table visée. */
    private Map<String, String> foreignKeys(String table) {
        Map<String, String> keys = new LinkedHashMap<>();
        jdbc.execute(
                (java.sql.Connection c) -> {
                    for (String name : List.of(table, table.toUpperCase(Locale.ROOT))) {
                        try (java.sql.ResultSet rs =
                                c.getMetaData().getImportedKeys(null, null, name)) {
                            while (rs.next()) {
                                keys.put(
                                        rs.getString("FKCOLUMN_NAME").toLowerCase(Locale.ROOT),
                                        rs.getString("PKTABLE_NAME").toLowerCase(Locale.ROOT));
                            }
                        }
                        if (!keys.isEmpty()) {
                            break;
                        }
                    }
                    return null;
                });
        return keys;
    }

    /**
     * Insère la ligne marquée et renvoie son id ; une clé étrangère obligatoire est remplie par une
     * ligne de l'agence A insérée d'abord dans la table visée (ou celle déjà insérée).
     */
    Long insert(String table, Map<String, Object> overrides) {
        return insert(table, overrides, new java.util.HashSet<>());
    }

    private Long insert(
            String table, Map<String, Object> overrides, java.util.Set<String> visiting) {
        if (seeded.containsKey(table)) {
            return seeded.get(table);
        }
        visiting.add(table);
        Map<String, String> foreignKeys = foreignKeys(table);
        List<Map<String, Object>> columns =
                jdbc.queryForList(
                        "SELECT LOWER(column_name) AS name, is_nullable AS nullable, LOWER(data_type)"
                                + " AS type, column_default AS def, character_maximum_length AS"
                                + " len FROM information_schema.columns WHERE LOWER(table_name) = ?"
                                + " AND LOWER(table_schema) = 'public' ORDER BY ordinal_position",
                        table);
        if (columns.isEmpty()) {
            throw new IllegalStateException("table introuvable : " + table);
        }
        // Une table à ligne unique impose son identifiant (portal_assistant_settings : id = 1).
        long id =
                overrides.get("id") instanceof Number fixed
                        ? fixed.longValue()
                        : 900_000_000L
                                + Math.floorMod(
                                        UUID.randomUUID().getLeastSignificantBits(), 99_999_999L);
        List<String> names = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        for (Map<String, Object> column : columns) {
            String name = (String) column.get("name");
            String type = (String) column.get("type");
            boolean nullable = "YES".equalsIgnoreCase(String.valueOf(column.get("nullable")));
            Number len = (Number) column.get("len");
            Object value;
            if (overrides.containsKey(name)) {
                value = overrides.get(name);
            } else if (name.equals("status") && STATES.containsKey(table)) {
                value = STATES.get(table);
            } else if (name.matches("(.*_)?(status|state|provider)") && !allowed(table, name).isEmpty()) {
                List<String> states = allowed(table, name);
                value = states.contains("ACTIVE") ? "ACTIVE" : states.get(0);
            } else if (name.equals("id")) {
                value = id;
            } else if (name.equals("suspended_at")
                    || name.equals("closed_at") && table.equals("organization")
                    || name.equals("platform_held_at")
                    || name.equals("replaced_at")) {
                continue; // date remplie = suspendue par Atlas, tout serait refusé (SF-26)
            } else if (name.equals("org_id") || name.endsWith("_org_id")) {
                value = orgId;
            } else if (references.containsKey(name)) {
                value = references.get(name);
            } else if (foreignKeys.containsKey(name)) {
                String parent = foreignKeys.get(name);
                if (seeded.containsKey(parent)) {
                    value = seeded.get(parent);
                } else if (nullable || visiting.contains(parent)) {
                    continue;
                } else {
                    value = insert(parent, OVERRIDES.getOrDefault(parent, Map.of()), visiting);
                }
            } else if (name.endsWith("_id") && nullable) {
                continue;
            } else if (FIXED.containsKey(name) && isText(type)) {
                value = FIXED.get(name);
            } else {
                value = sample(type, len, name);
                if (value == null) {
                    continue;
                }
            }
            names.add(name);
            values.add(value);
        }
        jdbc.update(
                "INSERT INTO "
                        + table
                        + " ("
                        + String.join(", ", names)
                        + ") VALUES ("
                        + String.join(", ", names.stream().map(n -> "?").toList())
                        + ")",
                values.toArray());
        seeded.put(table, id);
        return id;
    }

    /** États acceptés par le CHECK de la colonne (V244) : le marqueur y serait refusé. */
    private List<String> allowed(String table, String column) {
        List<String> clauses =
                jdbc.queryForList(
                        "SELECT c.check_clause FROM information_schema.constraint_column_usage u"
                                + " JOIN information_schema.check_constraints c"
                                + " ON c.constraint_schema = u.constraint_schema"
                                + " AND c.constraint_name = u.constraint_name"
                                + " WHERE LOWER(u.table_name) = ? AND LOWER(u.column_name) = ?",
                        String.class,
                        table,
                        column);
        return java.util.regex.Pattern.compile("'([^']+)'")
                .matcher(String.join(" ", clauses))
                .results()
                .map(m -> m.group(1))
                .toList();
    }

    /** États choisis quand le premier accepté ne convient pas. */
    private static final Map<String, String> STATES =
            Map.of(
                    "agency_invoice", "OPEN",
                    "fee_invoice_request", "DRAFT",
                    "fee_payment", "RECORDED",
                    "mandate", "MANDATE_ACTIVE",
                    "mandate_request", "MREQ_OPEN",
                    "mandate_proposal", "MPROP_SENT",
                    "mandate_offer", "OFFER_PENDING",
                    "signature_request", "PENDING");

    /** Valeurs propres à une table (contraintes d'énumération). */
    static final Map<String, Map<String, Object>> OVERRIDES =
            Map.of(
                    "custom_domain_mapping", Map.of("status", "active"),
                    // invariant facture-montants : TTC = HT + TVA
                    "agency_invoice",
                            Map.of(
                                    "amount_ht_cents",
                                    100,
                                    "tva_cents",
                                    20,
                                    "amount_ttc_cents",
                                    120),
                    "data_export_request", Map.of("export_format", "json", "status", "completed"),
                    "referral_partner",
                            Map.of("type", "CLIENT", "status", "ACTIF", "legal_status", "SOCIETE"),
                    "referral_attribution", Map.of("source", "LIEN", "status", "EN_ATTENTE"),
                    "referral_reward", Map.of("type", "AVOIR", "status", "ACQUISE"),
                    "referral_payout", Map.of("status", "PREPARE", "quarter", "2027-T1"),
                    // une seule ligne, d'identifiant 1 (V282) ; plafond dans les bornes de l'écran
                    "portal_assistant_settings", Map.of("id", 1, "daily_cap", 1500));

    private static boolean isText(String type) {
        return type.contains("char") || type.contains("text") || type.contains("clob");
    }

    private Object sample(String type, Number len, String name) {
        if (isText(type)) {
            String text =
                    name.contains("email") ? mark.toLowerCase(Locale.ROOT) + "@exemple.ma" : mark;
            int max = len == null ? Integer.MAX_VALUE : len.intValue();
            return text.length() > max ? text.substring(0, max) : text;
        }
        if (type.contains("json")) {
            return "{\"note\":\"" + mark + "\"}";
        }
        if (type.contains("bool")) {
            return false;
        }
        if (type.contains("timestamp")) {
            return Timestamp.valueOf(LocalDateTime.now());
        }
        if (type.equals("date")) {
            return java.sql.Date.valueOf(LocalDate.now());
        }
        if (type.contains("uuid")) {
            return UUID.randomUUID();
        }
        if (type.contains("int")
                || type.contains("numeric")
                || type.contains("decimal")
                || type.contains("double")
                || type.contains("real")
                || type.contains("float")) {
            return 1;
        }
        if (type.contains("binary") || type.contains("blob") || type.contains("bytea")) {
            return mark.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        }
        return null;
    }
}
