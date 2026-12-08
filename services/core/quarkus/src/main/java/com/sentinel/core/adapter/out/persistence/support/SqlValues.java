package com.sentinel.core.adapter.out.persistence.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.UUID;

/** Conversões defensivas dos valores devolvidos por consultas SQL nativas (o tipo Java varia com o driver). */
public final class SqlValues {

    private SqlValues() {
    }

    /**
     * Parâmetro opcional para SQL nativo: nulo vira "" e o SQL usa {@code NULLIF(CAST(?n AS text), '')}.
     * Evita que o Hibernate envie o nulo sem tipo (o PostgreSQL o trataria como bytea).
     */
    public static String optional(Object value) {
        return value == null ? "" : value.toString();
    }

    public static UUID uuid(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof UUID id ? id : UUID.fromString(value.toString());
    }

    public static String string(Object value) {
        return value == null ? null : value.toString();
    }

    public static long longValue(Object value) {
        return value == null ? 0L : ((Number) value).longValue();
    }

    public static double doubleValue(Object value) {
        return value == null ? 0d : ((Number) value).doubleValue();
    }

    public static Instant instant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof OffsetDateTime odt) {
            return odt.toInstant();
        }
        if (value instanceof ZonedDateTime zdt) {
            return zdt.toInstant();
        }
        if (value instanceof Timestamp ts) {
            return ts.toInstant();
        }
        if (value instanceof LocalDateTime ldt) {
            return ldt.toInstant(ZoneOffset.UTC);
        }
        throw new IllegalArgumentException("Tipo de data/hora inesperado: " + value.getClass());
    }

    public static LocalDate localDate(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDate date) {
            return date;
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate();
        }
        return LocalDate.parse(value.toString());
    }
}
