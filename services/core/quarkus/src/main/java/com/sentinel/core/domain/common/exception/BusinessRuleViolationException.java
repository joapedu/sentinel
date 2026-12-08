package com.sentinel.core.domain.common.exception;

/** Regra de negócio violada por um dado bem formado (ex.: evento de outro projeto). Vira HTTP 422. */
public class BusinessRuleViolationException extends RuntimeException {
    private final String field;

    public BusinessRuleViolationException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
