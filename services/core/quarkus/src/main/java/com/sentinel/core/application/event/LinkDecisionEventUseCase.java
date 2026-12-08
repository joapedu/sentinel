package com.sentinel.core.application.event;

import com.sentinel.core.domain.common.exception.DuplicateResourceException;
import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.decision.TechnicalDecisionRepository;
import com.sentinel.core.domain.event.DecisionEventLinkRepository;
import com.sentinel.core.domain.event.LinkedEvent;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import com.sentinel.core.domain.project.ProjectRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.UUID;

/**
 * A8 vincular_evento — decisão e evento do mesmo projeto, sem repetir o vínculo (R6).
 * A PK composta impede o vínculo duplicado e o trigger recusa evento de outro projeto; o
 * histórico EVENTO_VINCULADO é gravado por trigger na mesma transação.
 */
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

    public ProjectEvent link(UUID projectId, UUID decisionId, UUID eventId, UUID ownerId) {
        requireDecision(projectId, decisionId, ownerId);
        ProjectEvent event = eventRepository.findByIdAndProjectId(eventId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Evento não encontrado com id: " + eventId));
        if (!linkRepository.link(decisionId, eventId)) {
            throw new DuplicateResourceException("O evento já está vinculado a esta decisão");
        }
        return event;
    }

    public List<LinkedEvent> list(UUID projectId, UUID decisionId, UUID ownerId) {
        requireDecision(projectId, decisionId, ownerId);
        return linkRepository.findLinkedEvents(decisionId);
    }

    private void requireDecision(UUID projectId, UUID decisionId, UUID ownerId) {
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        decisionRepository.findByIdAndProjectId(decisionId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Decisão técnica não encontrada com id: " + decisionId));
    }
}
