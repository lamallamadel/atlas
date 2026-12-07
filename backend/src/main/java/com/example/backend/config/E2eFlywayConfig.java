package com.example.backend.config;

import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.jpa.autoconfigure.EntityManagerFactoryDependsOnPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

/**
 * Migrations Flyway pour les profils des parcours Playwright ({@code e2e-h2-mock}, {@code
 * e2e-postgres-mock}).
 *
 * <p>Avec Spring Boot 4, la configuration automatique de Flyway est dans le module {@code
 * spring-boot-flyway}, que l'application n'embarque pas (seulement en test) : les réglages {@code
 * spring.flyway.*} restent sans effet dans le jar. Ces profils exécutent donc les migrations
 * eux-mêmes, avant la création de l'{@code EntityManagerFactory}. Le comportement de production
 * n'est pas modifié ici (décision à prendre à part).
 */
@Configuration
@Profile({"e2e-h2-mock", "e2e-postgres-mock"})
public class E2eFlywayConfig {

    /** La base doit être migrée avant que Hibernate ne la lise. */
    static class JpaAfterFlyway extends EntityManagerFactoryDependsOnPostProcessor {
        JpaAfterFlyway() {
            super("e2eFlyway");
        }
    }

    @Bean
    static JpaAfterFlyway e2eJpaAfterFlyway() {
        return new JpaAfterFlyway();
    }

    @Bean(initMethod = "migrate")
    Flyway e2eFlyway(DataSource dataSource, Environment env) {
        Binder binder = Binder.get(env);
        List<String> locations =
                binder.bind("spring.flyway.locations", Bindable.listOf(String.class))
                        .orElse(List.of("classpath:db/migration"));
        Map<String, String> placeholders =
                binder.bind(
                                "spring.flyway.placeholders",
                                Bindable.mapOf(String.class, String.class))
                        .orElse(Map.of("json_type", "JSON", "json_format", "FORMAT JSON"));
        return Flyway.configure()
                .dataSource(dataSource)
                .locations(locations.toArray(String[]::new))
                .placeholders(placeholders)
                .baselineOnMigrate(true)
                .load();
    }
}
