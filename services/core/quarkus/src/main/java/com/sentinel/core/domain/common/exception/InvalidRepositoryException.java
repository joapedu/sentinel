package com.sentinel.core.domain.common.exception;

/** O repositório informado não é aceito pela fonte externa. */
public class InvalidRepositoryException extends RuntimeException {
    public InvalidRepositoryException(String message) {
        super(message);
    }
}
