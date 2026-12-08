package com.sentinel.core.domain.common.exception;

/** Já existe uma sincronização em andamento, ou a última foi há pouco tempo. Vira HTTP 409. */
public class SyncInProgressException extends RuntimeException {
    public SyncInProgressException(String repository) {
        super("Sincronização de " + repository + " em andamento ou feita há menos tempo que o intervalo mínimo");
    }
}
