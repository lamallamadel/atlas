package com.example.backend.support;

import org.hibernate.dialect.H2Dialect;
import org.hibernate.type.SqlTypes;

/**
 * H2 pour la comparaison du schéma ({@code ddl-auto: validate}) : une date {@code LocalDateTime} est
 * stockée avec son fuseau (V242). Le pilote PostgreSQL annonce déjà les deux types comme un seul.
 */
public class ZonedH2Dialect extends H2Dialect {

    @Override
    public boolean equivalentTypes(int typeCode1, int typeCode2) {
        return super.equivalentTypes(typeCode1, typeCode2)
                || (isDateTime(typeCode1) && isDateTime(typeCode2));
    }

    private static boolean isDateTime(int typeCode) {
        return typeCode == SqlTypes.TIMESTAMP || typeCode == SqlTypes.TIMESTAMP_WITH_TIMEZONE;
    }
}
