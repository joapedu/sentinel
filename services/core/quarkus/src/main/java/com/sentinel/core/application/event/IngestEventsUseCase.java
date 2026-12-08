package com.sentinel.core.application.event;

import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import com.sentinel.core.domain.project.ProjectRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.UUID;

/** Persiste um lote de eventos de forma idempotente e atômica (mesmo projeto, tipo e id externo = atualização). */
@ApplicationScoped
public class IngestEventsUseCase {
    public record Result(int received, int created, int updated) {
    }

    private final ProjectRepository projectRepository;
    private final ProjectEventRepository eventRepository;

    @Inject
    public IngestEventsUseCase(ProjectRepository projectRepository, ProjectEventRepository eventRepository) {
        this.projectRepository = projectRepository;
        this.eventRepository = eventRepository;
    }

    @Transactional
    public Result execute(UUID projectId, List<ProjectEvent> events) {
        if (!projectRepository.existsById(projectId)) {
            throw new ResourceNotFoundException("Projeto não encontrado com id: " + projectId);
        }
        int created = 0;
        for (ProjectEvent event : events) {
            if (eventRepository.upsert(event)) {
                created++;
            }
        }
        return new Result(events.size(), created, events.size() - created);
    }
}
