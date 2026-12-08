package com.sentinel.core.application.query;

import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.event.PendingEvent;
import com.sentinel.core.domain.project.ProjectRepository;
import com.sentinel.core.domain.query.ProjectQueries;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.UUID;

/** C5 eventos_sem_decisao — PRs mesclados sem decisão ligada: mudanças sem o motivo registrado (R4, R6). */
@ApplicationScoped
public class PendingEventsUseCase {
    private final ProjectRepository projectRepository;
    private final ProjectQueries queries;

    @Inject
    public PendingEventsUseCase(ProjectRepository projectRepository, ProjectQueries queries) {
        this.projectRepository = projectRepository;
        this.queries = queries;
    }

    public List<PendingEvent> execute(UUID projectId, UUID ownerId, int days) {
        if (days < 1 || days > 365) {
            throw new IllegalArgumentException("O período deve ser de 1 a 365 dias");
        }
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        return queries.pendingEvents(projectId, days);
    }
}
