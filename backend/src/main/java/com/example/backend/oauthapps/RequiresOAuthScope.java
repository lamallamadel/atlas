package com.example.backend.oauthapps;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Portée qu'un jeton d'application doit porter pour cette route de l'API publique (SF-28,
 * EX-OAU-006). Une route sans cette annotation est refusée à tout jeton : seule une clé d'API y
 * entre.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresOAuthScope {
    OAuthScope value();
}
