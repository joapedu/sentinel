package com.sentinel.core.domain.history;

import com.sentinel.core.domain.common.PageResult;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** Porta de leitura do histórico (E7). A escrita é feita pelo banco (triggers) e pela sincronização. */
public interface ProjectHistoryRepository {

    /**
     * Ações do projeto da mais recente para a mais antiga.
     *
     * @param from    início inclusivo (opcional)
     * @param to      fim exclusivo (opcional)
     * @param actions filtro de ações; vazio = todas
     */
    PageResult<HistoryEntry> findByProject(UUID projectId, Instant from, Instant to,
                                           Set<HistoryAction> actions, int page, int size);
}
