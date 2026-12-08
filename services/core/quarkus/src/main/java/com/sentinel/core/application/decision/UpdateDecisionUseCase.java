package com.sentinel.core.application.decision;

import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.decision.TechnicalDecision;
import com.sentinel.core.domain.decision.TechnicalDecisionRepository;
import com.sentinel.core.domain.project.ProjectRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.UUID;

/**
 * A9 atualizar_decisao — título, contexto e/ou justificativa. A linha fica travada durante a
 * alteração (duas pessoas editando ao mesmo tempo não se sobrescrevem) e o trigger do banco
 * guarda no histórico o valor antigo de cada campo alterado.
 */
@ApplicationScoped
public class UpdateDecisionUseCase {
    private final ProjectRepository projectRepository;
    private final TechnicalDecisionRepository decisionRepository;

    @Inject
    public UpdateDecisionUseCase(ProjectRepository projectRepository, TechnicalDecisionRepository decisionRepository) {
        this.projectRepository = projectRepository;
        this.decisionRepository = decisionRepository;
    }

    public TechnicalDecision execute(UUID projectId, UUID decisionId, UUID ownerId,
                                     String title, String context, String description) {
        if (title == null && context == null && description == null) {
            throw new IllegalArgumentException("Informe ao menos um campo: title, context ou description");
        }
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        return decisionRepository.updateContent(decisionId, projectId, title, context, description)
                .orElseThrow(() -> new ResourceNotFoundException("Decisão técnica não encontrada com id: " + decisionId));
    }
}
