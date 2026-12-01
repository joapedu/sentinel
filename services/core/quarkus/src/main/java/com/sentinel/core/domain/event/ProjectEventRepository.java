package com.sentinel.core.domain.event;

import com.sentinel.core.domain.common.PageResult;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface ProjectEventRepository {
    /** Insere o evento ou atualiza o existente (mesmo projeto, tipo e id externo). Retorna true se foi criado. */
    boolean upsert(ProjectEvent event);

    Optional<ProjectEvent> findByIdAndProjectId(UUID id, UUID projectId);

    PageResult<ProjectEvent> search(UUID projectId, EventType typeFilter, String textFilter, int page, int size);

    Optional<Instant> findLastSourceUpdatedAt(UUID projectId);
}
