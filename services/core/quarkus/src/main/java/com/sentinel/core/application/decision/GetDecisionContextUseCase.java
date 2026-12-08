package com.sentinel.core.application.decision;

import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.decision.DecisionContext;
import com.sentinel.core.domain.decision.TechnicalDecision;
import com.sentinel.core.domain.decision.TechnicalDecisionRepository;
import com.sentinel.core.domain.event.DecisionEventLinkRepository;
import com.sentinel.core.domain.project.ProjectRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.UUID;

/**
 * C2 ver_contexto_decisao — o porquê completo: a decisão com a issue que descreveu o problema,
 * o PR que fez a mudança e os commits, cada um com o link no GitHub.
 */
@ApplicationScoped
public class GetDecisionContextUseCase {
    private final ProjectRepository projectRepository;
    private final TechnicalDecisionRepository decisionRepository;
    private final DecisionEventLinkRepository linkRepository;

    @Inject
    public GetDecisionContextUseCase(ProjectRepository projectRepository,
                                     TechnicalDecisionRepository decisionRepository,
                                     DecisionEventLinkRepository linkRepository) {
        this.projectRepository = projectRepository;
        this.decisionRepository = decisionRepository;
        this.linkRepository = linkRepository;
    }

    public DecisionContext execute(UUID projectId, UUID decisionId, UUID ownerId) {
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        TechnicalDecision decision = decisionRepository.findByIdAndProjectId(decisionId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Decisão técnica não encontrada com id: " + decisionId));
        return new DecisionContext(decision, linkRepository.findLinkedEvents(decisionId));
    }
}
