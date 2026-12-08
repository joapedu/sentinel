package com.sentinel.core.domain.event;

import com.sentinel.core.domain.common.PageResult;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Porta de persistência dos eventos técnicos (E4). */
public interface ProjectEventRepository {
    /**
     * Insere o evento ou atualiza o existente (mesmo repositório, tipo e id externo).
     *
     * @return true se foi inserido, false se já existia e foi atualizado
     */
    boolean upsert(ProjectEvent event);

    /** Evento de qualquer repositório do projeto. */
    Optional<ProjectEvent> findByIdAndProjectId(UUID id, UUID projectId);

    /** Dos ids informados, os que existem em repositórios do projeto. */
    List<ProjectEvent> findByIdsInProject(Collection<UUID> ids, UUID projectId);

    /**
     * Eventos do projeto (ou de um repositório dele), do mais recente para o mais antigo.
     * Filtros nulos são ignorados.
     */
    PageResult<ProjectEvent> search(UUID projectId, UUID repositoryId, EventType typeFilter, EventState stateFilter,
                                    String textFilter, int page, int size);
}
