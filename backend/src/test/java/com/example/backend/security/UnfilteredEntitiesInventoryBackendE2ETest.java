package com.example.backend.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.hibernate.annotations.Filter;
import org.junit.jupiter.api.Test;

/**
 * Lot T4 : toute entité qui échappe au filtre d'agence est déclarée dans {@link
 * UnfilteredEntities}, avec la raison et la protection qui la remplace. {@code BaseEntity} déclare
 * le filtre mais ne l'applique pas : une entité qui en hérite sans {@code @Filter} n'est pas
 * protégée (cas de {@code WebhookSubscriptionEntity}).
 */
@BackendE2ETest
class UnfilteredEntitiesInventoryBackendE2ETest extends BaseBackendE2ETest {

    @PersistenceContext private EntityManager entityManager;

    private static boolean filteredByAgency(Class<?> type) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Filter f : c.getAnnotationsByType(Filter.class)) {
                if ("orgIdFilter".equals(f.name())) {
                    return true;
                }
            }
        }
        return false;
    }

    private Set<String> unfiltered() {
        Set<String> out = new TreeSet<>();
        entityManager.getMetamodel().getEntities().stream()
                .map(e -> e.getJavaType())
                .filter(t -> !filteredByAgency(t))
                .forEach(t -> out.add(t.getSimpleName()));
        return out;
    }

    @Test
    void everyEntityWithoutTheAgencyFilterIsDeclaredWithItsProtection() {
        List<String> undeclared = new ArrayList<>();
        for (String entity : unfiltered()) {
            if (!UnfilteredEntities.REGISTRY.containsKey(entity)) {
                undeclared.add(entity);
            }
        }
        assertThat(undeclared)
                .as(
                        "entités sans filtre d'agence non déclarées : ajouter @Filter(orgIdFilter)"
                                + " ou les classer dans UnfilteredEntities")
                .isEmpty();
    }

    @Test
    void theRegistryHasNoStaleEntries() {
        Set<String> unfiltered = unfiltered();
        List<String> stale =
                UnfilteredEntities.REGISTRY.keySet().stream()
                        .filter(e -> !unfiltered.contains(e))
                        .toList();
        assertThat(stale)
                .as("entrées du registre désormais filtrées ou disparues : les retirer")
                .isEmpty();
    }
}
