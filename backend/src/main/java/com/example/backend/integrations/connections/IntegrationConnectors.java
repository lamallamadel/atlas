package com.example.backend.integrations.connections;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Les connecteurs déclarés dans l'application, par éditeur et produit. */
@Component
public class IntegrationConnectors {

    private final Map<IntegrationProduct, Map<IntegrationProvider, IntegrationConnector>> byApp =
            new EnumMap<>(IntegrationProduct.class);

    public IntegrationConnectors(ObjectProvider<IntegrationConnector> all) {
        all.orderedStream()
                .forEach(
                        c -> {
                            IntegrationConnector previous =
                                    byApp.computeIfAbsent(
                                                    c.product(),
                                                    p -> new EnumMap<>(IntegrationProvider.class))
                                            .put(c.provider(), c);
                            if (previous != null) {
                                throw new IllegalStateException(
                                        "Deux connecteurs pour "
                                                + c.provider()
                                                + " "
                                                + c.product());
                            }
                        });
    }

    public Optional<IntegrationConnector> find(
            IntegrationProvider provider, IntegrationProduct product) {
        return Optional.ofNullable(byApp.getOrDefault(product, Map.of()).get(provider));
    }

    public List<IntegrationConnector> all() {
        return byApp.values().stream().flatMap(m -> m.values().stream()).toList();
    }
}
