package com.example.backend.publicapi;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Portée que la clé d'API doit avoir pour cette route de {@code /api/public/v1} (SF-20,
 * EX-API-015) ; sans elle, {@link ApiScopeInterceptor} répond 403 {@code API_SCOPE_REQUIRED}.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresApiScope {
    ApiScope value();
}
