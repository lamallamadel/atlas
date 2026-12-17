package com.example.backend.config;

import org.springframework.boot.tomcat.ConfigurableTomcatWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Nombre de langues acceptées dans {@code Accept-Language}. Depuis Tomcat 11.0.27 (Spring Boot 4.0.10), au-delà de 10
 * langues la requête finit en erreur 500 : un navigateur réglé sur 14 langues ne voyait plus rien.
 * La taille des en-têtes (8 Ko) reste la vraie protection.
 */
@Configuration
public class TomcatLocaleConfig {

    static final int MAX_LOCALES = 100;

    @Bean
    public WebServerFactoryCustomizer<ConfigurableTomcatWebServerFactory> localeCountCustomizer() {
        return factory ->
                factory.addConnectorCustomizers(
                        connector -> connector.setMaxLocaleCount(MAX_LOCALES));
    }
}
