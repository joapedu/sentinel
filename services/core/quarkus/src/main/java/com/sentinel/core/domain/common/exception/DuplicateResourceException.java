package com.sentinel.core.domain.common.exception;

/** Violação de unicidade de negócio (nome de projeto repetido, vínculo repetido...). Vira HTTP 409. */
public class DuplicateResourceException extends RuntimeException {
    public DuplicateResourceException(String message) {
        super(message);
    }
}
