package com.example.backend.config;

import com.example.backend.service.AnnoncePublicationService;
import com.example.backend.util.CurrentUser;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Configuration
@EnableJpaAuditing(auditorAwareRef = "auditorProvider")
public class JpaAuditingConfig {

    @Bean
    public AuditorAware<String> auditorProvider() {
        return new AuditorAwareImpl();
    }

    /**
     * Implementation of AuditorAware to provide the current auditor (user) for JPA auditing. This
     * is used to automatically populate createdBy and updatedBy fields.
     */
    static class AuditorAwareImpl implements AuditorAware<String> {

        private static String apiKeyAuthor() {
            if (org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()
                    instanceof org.springframework.web.context.request.ServletRequestAttributes r) {
                Object name = r.getRequest().getAttribute("apiKeyName");
                if (name != null) {
                    return com.example.backend.publicapi.PublicApiLeadService.author(
                            name.toString());
                }
            }
            return null;
        }

        @Override
        public Optional<String> getCurrentAuditor() {
            // Écriture par l'API publique (SF-20) : signée du nom de la clé, pas « system ».
            String apiKeyAuthor = apiKeyAuthor();
            if (apiKeyAuthor != null) {
                return Optional.of(apiKeyAuthor);
            }
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

            if (authentication == null || !authentication.isAuthenticated()) {
                return Optional.of("system");
            }

            // Décision de l'équipe Atlas sur la donnée d'une agence (SF-26) : l'agence lit «
            // modifié
            // par », le journal de la plateforme garde la personne.
            if (isPlatformDecision()) {
                return Optional.of(AnnoncePublicationService.ATLAS_TEAM);
            }

            // Extract username from JWT if available
            Object principal = authentication.getPrincipal();
            if (principal instanceof Jwt jwt) {
                String subject = jwt.getSubject();
                if (subject != null && !subject.isEmpty()) {
                    return Optional.of(subject);
                }
            }

            // Fallback to authentication name
            String name = authentication.getName();
            if (name != null && !name.isEmpty() && !"anonymousUser".equals(name)) {
                return Optional.of(name);
            }

            return Optional.of("system");
        }

        private static boolean isPlatformDecision() {
            return RequestContextHolder.getRequestAttributes()
                            instanceof ServletRequestAttributes attributes
                    && attributes.getRequest().getRequestURI().startsWith("/api/v1/admin/")
                    && CurrentUser.hasAnyRole("SUPER_ADMIN", "MODERATOR");
        }
    }
}
