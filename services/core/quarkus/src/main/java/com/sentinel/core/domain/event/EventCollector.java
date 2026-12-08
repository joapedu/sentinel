package com.sentinel.core.domain.event;

import java.time.Instant;
import java.util.List;

/**
 * Porta para a coleta de eventos de um repositório externo (implementada pelo serviço Go via gRPC).
 *
 * @throws com.sentinel.core.domain.common.exception.CollectorUnavailableException se o coletor não responder a tempo
 * @throws com.sentinel.core.domain.common.exception.InvalidRepositoryException se o repositório for inválido
 * @throws com.sentinel.core.domain.common.exception.ExternalRepositoryNotFoundException se o repositório não existir
 */
public interface EventCollector {
    /** Eventos do repositório (owner/repo) alterados desde {@code since}; {@code null} significa todo o histórico. */
    List<CollectedEvent> collect(String repository, Instant since);
}
