package com.sentinel.core.domain.event;

import com.sentinel.core.domain.repository.RepositoryInfo;
import java.time.Instant;
import java.util.List;

/**
 * Porta para a fonte externa de eventos (implementada pelo serviço Go via gRPC).
 *
 * <p>Os métodos podem lançar {@code CollectorUnavailableException} (coletor fora do ar ou prazo
 * esgotado), {@code InvalidRepositoryException} e {@code ExternalRepositoryNotFoundException}.
 */
public interface EventCollector {
    /** Eventos do repositório (owner/repo) alterados desde {@code since}; {@code null} significa todo o histórico. */
    List<CollectedEvent> collect(String repository, Instant since);

    /** Dados do repositório na fonte (existência, visibilidade e URL), usados ao vinculá-lo (A5). */
    RepositoryInfo describe(String repository);
}
