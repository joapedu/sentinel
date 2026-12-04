package com.sentinel.core.application.event;

import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.decision.TechnicalDecisionRepository;
import com.sentinel.core.domain.event.DecisionEventLinkRepository;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import com.sentinel.core.domain.project.ProjectRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class LinkDecisionEventUseCase {
    private final ProjectRepository projectRepository;
    private final TechnicalDecisionRepository decisionRepository;
    private final ProjectEventRepository eventRepository;
    private final DecisionEventLinkRepository linkRepository;

    @Inject
    public LinkDecisionEventUseCase(
            ProjectRepository projectRepository,
            TechnicalDecisionRepository decisionRepository,
            ProjectEventRepository eventRepository,
            DecisionEventLinkRepository linkRepository
    ) {
        this.projectRepository = projectRepository;
        this.decisionRepository = decisionRepository;
        this.eventRepository = eventRepository;
        this.linkRepository = linkRepository;
    }

    /** Vincula (de forma idempotente) um evento do projeto a uma decisão técnica. */
    public ProjectEvent link(UUID projectId, UUID decisionId, UUID eventId, UUID ownerId) {
        requireDecision(projectId, decisionId, ownerId);
        ProjectEvent event = eventRepository.findByIdAndProjectId(eventId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento não encontrado com id: " + eventId));
        linkRepository.link(decisionId, eventId);
        return event;
    }

    public List<ProjectEvent> list(UUID projectId, UUID decisionId, UUID ownerId) {
        requireDecision(projectId, decisionId, ownerId);
        return linkRepository.findEventsByDecisionId(decisionId);
    }

    private void requireDecision(UUID projectId, UUID decisionId, UUID ownerId) {
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        decisionRepository.findByIdAndProjectId(decisionId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Decisão técnica não encontrada com id: " + decisionId));
    }
}
