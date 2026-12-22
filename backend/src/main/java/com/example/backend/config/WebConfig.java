package com.example.backend.config;

import com.example.backend.entitlement.RequiresFeatureInterceptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final ObjectProvider<HibernateFilterInterceptor> interceptorProvider;
    private final ObjectProvider<RequiresFeatureInterceptor> featureInterceptorProvider;
    private final ObjectProvider<com.example.backend.billing.SubscriptionGuard>
            subscriptionGuardProvider;
    private final ObjectProvider<com.example.backend.platform.SuspensionGuard>
            suspensionGuardProvider;
    private final ObjectProvider<com.example.backend.platform.SupportAccessGuard>
            supportGuardProvider;
    private final ObjectProvider<com.example.backend.publicapi.ApiScopeInterceptor>
            apiScopeProvider;

    public WebConfig(
            ObjectProvider<HibernateFilterInterceptor> interceptorProvider,
            ObjectProvider<RequiresFeatureInterceptor> featureInterceptorProvider,
            ObjectProvider<com.example.backend.billing.SubscriptionGuard> subscriptionGuardProvider,
            ObjectProvider<com.example.backend.platform.SuspensionGuard> suspensionGuardProvider,
            ObjectProvider<com.example.backend.platform.SupportAccessGuard> supportGuardProvider,
            ObjectProvider<com.example.backend.publicapi.ApiScopeInterceptor> apiScopeProvider) {
        this.interceptorProvider = interceptorProvider;
        this.featureInterceptorProvider = featureInterceptorProvider;
        this.subscriptionGuardProvider = subscriptionGuardProvider;
        this.suspensionGuardProvider = suspensionGuardProvider;
        this.supportGuardProvider = supportGuardProvider;
        this.apiScopeProvider = apiScopeProvider;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        HibernateFilterInterceptor interceptor = interceptorProvider.getIfAvailable();
        if (interceptor != null) {
            // Après l'intercepteur open-in-view (ordre 0), qui ouvre la session de la requête.
            registry.addInterceptor(interceptor).order(Ordered.LOWEST_PRECEDENCE);
        }
        // Modules de l'agence (feature flags) : 403 avant d'entrer dans un contrôleur non inclus.
        RequiresFeatureInterceptor features = featureInterceptorProvider.getIfAvailable();
        if (features != null) {
            registry.addInterceptor(features);
        }
        // API publique : portée lecture ou écriture de la clé (SF-20, EX-API-015).
        com.example.backend.publicapi.ApiScopeInterceptor apiScope =
                apiScopeProvider.getIfAvailable();
        if (apiScope != null) {
            registry.addInterceptor(apiScope).addPathPatterns("/api/public/v1/**");
        }
        // Équipe Atlas dans une agence : accès support ouvert, en lecture seule.
        com.example.backend.platform.SupportAccessGuard support =
                supportGuardProvider.getIfAvailable();
        if (support != null) {
            registry.addInterceptor(support).order(Ordered.LOWEST_PRECEDENCE);
        }
        // Organisation suspendue par l'équipe Atlas : 403, avant toute autre règle de l'agence.
        com.example.backend.platform.SuspensionGuard suspension =
                suspensionGuardProvider.getIfAvailable();
        if (suspension != null) {
            registry.addInterceptor(suspension).order(Ordered.LOWEST_PRECEDENCE);
        }
        // Abonnement : lecture seule (402) après l'essai et le délai de grâce, une fois l'agence
        // vérifiée par l'intercepteur précédent.
        com.example.backend.billing.SubscriptionGuard guard =
                subscriptionGuardProvider.getIfAvailable();
        if (guard != null) {
            registry.addInterceptor(guard).order(Ordered.LOWEST_PRECEDENCE);
        }
    }

    @Configuration
    @Profile({"local", "e2e"})
    public static class LocalCorsConfig implements WebMvcConfigurer {
        @Override
        public void addCorsMappings(CorsRegistry registry) {
            registry.addMapping("/**").allowedOrigins("*").allowedMethods("*").allowedHeaders("*");
        }
    }

    @Configuration
    @Profile("prod")
    public static class ProdCorsConfig implements WebMvcConfigurer {

        @Value("${cors.allowed-origins}")
        private String[] allowedOrigins;

        @Override
        public void addCorsMappings(CorsRegistry registry) {
            registry.addMapping("/**")
                    .allowedOrigins(allowedOrigins)
                    .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
                    .allowedHeaders("*")
                    .allowCredentials(true);
        }
    }
}
