package com.example.backend.platform;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Écriture de l'équipe Atlas, notée au journal de la plateforme par {@link PlatformActionAspect}
 * quand elle réussit. Obligatoire sur toute route d'écriture de la plateforme (un test le vérifie).
 *
 * <p>{@code org}, {@code target} et {@code reason} sont des expressions SpEL : les paramètres par
 * leur nom ({@code #orgId}, {@code #body?.note()}) et {@code #result}, le corps de la réponse. Le
 * journal ne reçoit que ce qu'elles désignent, jamais la requête entière : n'y mettre ni secret ni
 * donnée personnelle.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface PlatformAction {

    /** Code écrit dans le journal, 64 caractères au plus. */
    String value();

    String org() default "";

    String target() default "";

    String reason() default "";
}
