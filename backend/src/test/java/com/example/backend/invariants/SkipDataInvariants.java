package com.example.backend.invariants;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Dispense un test (ou une classe) du contrôle {@link DataInvariants} après exécution. Réservé aux
 * tests qui fabriquent volontairement une donnée incohérente ; la raison est obligatoire.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface SkipDataInvariants {
    String value();
}
