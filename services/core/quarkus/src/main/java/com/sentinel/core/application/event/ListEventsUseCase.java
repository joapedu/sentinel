package com.sentinel.core.application.event;

import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import com.sentinel.core.domain.project.ProjectRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.UUID;

/** Histórico do projeto: eventos em ordem cronológica inversa, com filtro por tipo e busca textual. */
@ApplicationScoped
public class ListEventsUseCase {
    private final ProjectRepository projectRepository;
    private final ProjectEventRepository eventRepository;

    @Inject
    public ListEventsUseCase(ProjectRepository projectRepository, ProjectEventRepository eventRepository) {
        this.projectRepository = projectRepository;
        this.eventRepository = eventRepository;
    }

    public PageResult<ProjectEvent> execute(UUID projectId, UUID ownerId, EventType type, String text, int page, int size) {
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        int sanitizedPage = Math.max(0, page);
        int sanitizedSize = (size <= 0 || size > 100) ? 10 : size;
        return eventRepository.search(projectId, type, text, sanitizedPage, sanitizedSize);
    }
}
