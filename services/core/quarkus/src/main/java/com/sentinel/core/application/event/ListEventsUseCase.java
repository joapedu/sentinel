package com.sentinel.core.application.event;

import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import com.sentinel.core.domain.project.ProjectRepository;
import com.sentinel.core.domain.repository.CodeRepositoryRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.UUID;

/**
 * Histórico de eventos do projeto (C4 listar_eventos_repositorio): ordem cronológica inversa,
 * filtros por repositório, tipo e estado, e busca textual. Página de 1 a 50 itens.
 */
@ApplicationScoped
public class ListEventsUseCase {
    private final ProjectRepository projectRepository;
    private final CodeRepositoryRepository codeRepositoryRepository;
    private final ProjectEventRepository eventRepository;

    @Inject
    public ListEventsUseCase(ProjectRepository projectRepository,
                             CodeRepositoryRepository codeRepositoryRepository,
                             ProjectEventRepository eventRepository) {
        this.projectRepository = projectRepository;
        this.codeRepositoryRepository = codeRepositoryRepository;
        this.eventRepository = eventRepository;
    }

    public PageResult<ProjectEvent> execute(UUID projectId, UUID ownerId, EventType type, String text, int page,
                                            int size) {
        return execute(projectId, null, ownerId, type, null, text, page, size);
    }

    public PageResult<ProjectEvent> execute(UUID projectId, UUID repositoryId, UUID ownerId, EventType type,
                                            EventState state, String text, int page, int size) {
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        if (repositoryId != null && codeRepositoryRepository.findByIdAndProjectId(repositoryId, projectId).isEmpty()) {
            throw new ResourceNotFoundException("Repositório não encontrado com id: " + repositoryId);
        }
        if (text != null && !text.isBlank() && (text.trim().length() < 2 || text.trim().length() > 100)) {
            throw new IllegalArgumentException("O texto de busca deve ter de 2 a 100 caracteres");
        }
        int sanitizedPage = Math.max(0, page);
        int sanitizedSize = (size <= 0 || size > 50) ? 20 : size;
        return eventRepository.search(projectId, repositoryId, type, state, text, sanitizedPage, sanitizedSize);
    }
}
