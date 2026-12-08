package com.sentinel.core.domain.common.exception;

/** O coletor de eventos está fora do ar, sobrecarregado ou não respondeu dentro do prazo. */
public class CollectorUnavailableException extends RuntimeException {
    public CollectorUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
