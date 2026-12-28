package com.example.backend.ai;

import com.example.backend.security.AccessPolicy;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Noms de clients d'un texte libre que l'utilisateur peut lire (filtres d'agence et « mes dossiers
 * » de la requête, contacts confidentiels compris selon leurs droits).
 */
@Component
public class KnownNames {

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}][\\p{L}\\p{M}'’-]{2,40}");
    private static final int MAX_WORDS = 60;
    private static final int PER_QUERY = 20;

    @PersistenceContext private EntityManager em;

    /** Ajoute au masque les personnes dont le nom apparaît dans ces textes. */
    public void addTo(NameMask mask, List<String> texts) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            return;
        }
        Set<String> words = new LinkedHashSet<>();
        for (String t : texts) {
            Matcher m = WORD.matcher(t == null ? "" : t);
            while (m.find() && words.size() < MAX_WORDS) {
                String w = m.group().toLowerCase(Locale.ROOT);
                if (!NameMask.common(NameMask.fold(w))) {
                    words.add(w);
                    // Préposition arabe collée : « لكريم » cherche aussi « كريم ».
                    if ("لوبف".indexOf(w.charAt(0)) >= 0 && w.length() > 3) {
                        words.add(w.substring(1));
                    }
                }
            }
        }
        if (words.isEmpty()) {
            return;
        }
        Set<String> typed = new LinkedHashSet<>();
        words.forEach(w -> typed.add(NameMask.fold(w)));
        List<String> all = new ArrayList<>(words);
        for (int i = 0; i < all.size(); i += PER_QUERY) {
            List<String> some = all.subList(i, Math.min(all.size(), i + PER_QUERY));
            for (String name : contacts(orgId, some)) {
                add(mask, name, typed);
            }
            for (String name : leads(orgId, some)) {
                add(mask, name, typed);
            }
        }
    }

    private static void add(NameMask mask, String name, Set<String> typed) {
        for (String part : NameMask.fold(name).split("[^\\p{L}\\p{M}'-]+")) {
            if (part.length() >= 3 && typed.contains(part)) {
                mask.register(name, NameMask.CLIENT);
                return;
            }
        }
    }

    private List<String> contacts(String orgId, List<String> words) {
        return query(
                "SELECT DISTINCT c.displayName FROM ContactEntity c WHERE c.orgId = :orgId"
                        + " AND (:all = TRUE OR c.confidential = FALSE OR c.createdBy = :user)"
                        + " AND ",
                "c.displayName",
                orgId,
                words,
                true);
    }

    private List<String> leads(String orgId, List<String> words) {
        return query(
                "SELECT DISTINCT l.name FROM LeadEntity l WHERE l.orgId = :orgId AND ",
                "l.name",
                orgId,
                words,
                false);
    }

    private List<String> query(
            String head, String column, String orgId, List<String> words, boolean confidential) {
        StringBuilder q = new StringBuilder(head).append('(');
        for (int i = 0; i < words.size(); i++) {
            q.append(i == 0 ? "" : " OR ").append("LOWER(").append(column).append(") LIKE :w");
            q.append(i);
        }
        TypedQuery<String> query = em.createQuery(q.append(')').toString(), String.class);
        query.setParameter("orgId", orgId);
        for (int i = 0; i < words.size(); i++) {
            query.setParameter("w" + i, "%" + words.get(i) + "%");
        }
        if (confidential) {
            query.setParameter("all", AccessPolicy.isManagerOrAdmin());
            query.setParameter("user", CurrentUser.id().orElse(""));
        }
        return query.setMaxResults(200).getResultList();
    }
}
