package com.example.backend.service;

import com.example.backend.deals.PeopleService;
import com.example.backend.dto.SearchResponseDto;
import com.example.backend.dto.SearchResultDto;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recherche en base, sans moteur séparé : un dossier par le nom, le téléphone, l'e-mail ou le
 * numéro, une annonce par le titre ou le lieu, un contact par le nom ou les coordonnées. Le début
 * d'un mot suffit et les accents ne comptent pas. JPQL : les filtres d'agence et « mes dossiers »
 * s'appliquent, un dossier archivé reste caché.
 */
@Service
public class DatabaseSearchService {

    private static final String ACCENTS = "àâäáãéèêëîïíôöóùûüúçñ";
    private static final String PLAIN = "aaaaaeeeeiiiooouuuucn";
    private static final int MAX_WORDS = 6;

    @PersistenceContext private EntityManager em;

    private final PeopleService people;

    public DatabaseSearchService(PeopleService people) {
        this.people = people;
    }

    @Transactional(readOnly = true)
    public SearchResponseDto search(
            String query, String type, Map<String, Object> filters, int page, int size) {
        int from = Math.max(page, 0);
        int limit = Math.min(Math.max(size, 1), 100);
        Map<String, Object> wanted = filters == null ? Map.of() : filters;
        List<SearchResultDto> results = new ArrayList<>();
        long total = 0;
        if (type == null || type.isBlank() || "dossier".equalsIgnoreCase(type)) {
            Found<Dossier> found = dossiers(query, wanted, from, limit);
            found.rows().forEach(d -> results.add(row(d)));
            total += found.total();
        }
        // Un filtre porte sur les dossiers ou les annonces : un contact n'en a pas.
        if ((type == null || type.isBlank() || "contact".equalsIgnoreCase(type))
                && wanted.isEmpty()
                && query != null
                && !query.isBlank()) {
            var found = people.contacts(query.trim(), from, limit);
            found.content().forEach(c -> results.add(row(c)));
            total += found.totalElements();
        }
        if (type == null || type.isBlank() || "annonce".equalsIgnoreCase(type)) {
            Found<Annonce> found = annonces(query, wanted, from, limit);
            found.rows().forEach(a -> results.add(row(a)));
            total += found.total();
        }
        return new SearchResponseDto(results, total, false);
    }

    private record Found<T>(List<T> rows, long total) {}

    private Found<Dossier> dossiers(String query, Map<String, Object> filters, int page, int size) {
        Map<String, Object> params = new HashMap<>();
        StringBuilder where = new StringBuilder(" WHERE x.orgId = :orgId");
        String digits = phoneTail(query);
        if (digits != null) {
            params.put("digits", "%" + digits + "%");
            where.append(" AND (")
                    .append(compact("x.leadPhone"))
                    .append(" LIKE :digits OR CAST(x.id AS string) = :number)");
            params.put("number", query.trim());
        } else {
            int i = 0;
            for (String word : words(query)) {
                String p = "w" + i++;
                params.put(p, "%" + like(word) + "%");
                where.append(" AND (")
                        .append(plain("x.leadName"))
                        .append(" LIKE :" + p + " ESCAPE '\\' OR LOWER(x.leadEmail) LIKE :" + p)
                        .append(" ESCAPE '\\' OR ")
                        .append(plain("x.notes"))
                        .append(" LIKE :" + p + " ESCAPE '\\'");
                if (word.matches("#?\\d{1,9}")) {
                    where.append(" OR x.id = :id" + p);
                    params.put("id" + p, Long.valueOf(word.replace("#", "")));
                }
                where.append(")");
            }
        }
        equal(where, params, filters, "status", "source");
        return run("Dossier", Dossier.class, where, params, page, size);
    }

    private Found<Annonce> annonces(String query, Map<String, Object> filters, int page, int size) {
        Map<String, Object> params = new HashMap<>();
        StringBuilder where = new StringBuilder(" WHERE x.orgId = :orgId");
        int i = 0;
        for (String word : words(query)) {
            String p = "w" + i++;
            params.put(p, "%" + like(word) + "%");
            where.append(
                    Stream.of("title", "city", "district", "address", "description")
                            .map(f -> plain("x." + f) + " LIKE :" + p + " ESCAPE '\\'")
                            .collect(Collectors.joining(" OR ", " AND (", ")")));
        }
        equal(where, params, filters, "status", "type", "city");
        return run("Annonce", Annonce.class, where, params, page, size);
    }

    private <T> Found<T> run(
            String entity,
            Class<T> kind,
            StringBuilder where,
            Map<String, Object> params,
            int page,
            int size) {
        params.put("orgId", Objects.requireNonNull(TenantContext.getOrgId(), "agence absente"));
        TypedQuery<T> rows =
                em.createQuery(
                        "SELECT x FROM " + entity + " x" + where + " ORDER BY x.updatedAt DESC",
                        kind);
        TypedQuery<Long> count =
                em.createQuery("SELECT COUNT(x) FROM " + entity + " x" + where, Long.class);
        params.forEach(
                (k, v) -> {
                    rows.setParameter(k, v);
                    count.setParameter(k, v);
                });
        return new Found<>(
                rows.setFirstResult(page * size).setMaxResults(size).getResultList(),
                count.getSingleResult());
    }

    private static void equal(
            StringBuilder where,
            Map<String, Object> params,
            Map<String, Object> filters,
            String... fields) {
        for (String field : fields) {
            Object value = filters.get(field);
            if (value != null) {
                where.append(" AND CAST(x." + field + " AS string) = :f_" + field);
                params.put("f_" + field, value.toString());
            }
        }
    }

    /** Un numéro tapé avec 0, +212 ou 00212 : seuls ses chiffres utiles comptent. */
    static String phoneTail(String query) {
        if (query == null || !query.trim().matches("[+]?[\\d\\s().-]{4,}")) {
            return null;
        }
        String digits = query.replaceAll("\\D", "").replaceFirst("^(00212|212|00|0)", "");
        return digits.length() < 4 ? null : digits;
    }

    private static List<String> words(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        return Arrays.stream(unaccent(query.toLowerCase(Locale.ROOT)).trim().split("\\s+"))
                .limit(MAX_WORDS)
                .toList();
    }

    private static String unaccent(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            int i = ACCENTS.indexOf(c);
            out.append(i < 0 ? c : PLAIN.charAt(i));
        }
        return out.toString();
    }

    private static String plain(String path) {
        // Sans CAST, Hibernate ne connaît pas le type rendu et refuse LIKE.
        return "CAST(FUNCTION('translate', LOWER("
                + path
                + "), '"
                + ACCENTS
                + "', '"
                + PLAIN
                + "') AS string)";
    }

    private static String compact(String path) {
        return "REPLACE(REPLACE(REPLACE(" + path + ", ' ', ''), '.', ''), '-', '')";
    }

    private static String like(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static SearchResultDto row(Dossier d) {
        return new SearchResultDto(
                d.getId(),
                "dossier",
                d.getLeadName() == null || d.getLeadName().isBlank()
                        ? "Dossier n° " + d.getId()
                        : d.getLeadName(),
                join("Dossier n° " + d.getId(), d.getLeadPhone(), d.getLeadEmail()),
                1.0,
                d.getCreatedAt(),
                d.getUpdatedAt());
    }

    private static SearchResultDto row(Annonce a) {
        return new SearchResultDto(
                a.getId(),
                "annonce",
                a.getTitle(),
                join(a.getDistrict(), a.getCity()),
                1.0,
                a.getCreatedAt(),
                a.getUpdatedAt());
    }

    private static SearchResultDto row(PeopleService.ContactView c) {
        return new SearchResultDto(
                c.id(), "contact", c.displayName(), join(c.phone(), c.email()), 1.0, null, null);
    }

    private static String join(String... parts) {
        return Stream.of(parts)
                .filter(p -> p != null && !p.isBlank())
                .collect(Collectors.joining(" · "));
    }
}
