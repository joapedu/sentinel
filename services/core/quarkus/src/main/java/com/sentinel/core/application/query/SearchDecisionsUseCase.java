package com.sentinel.core.application.query;

import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.decision.DecisionSearchResult;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.project.ProjectRepository;
import com.sentinel.core.domain.query.ProjectQueries;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.util.UUID;

/**
 * C1 buscar_decisoes — a resposta direta à dor: a pessoa digita um assunto e encontra a decisão
 * sem abrir o GitHub. Busca textual em português (título, contexto e justificativa), só no
 * projeto do usuário (R2, R8), com filtro opcional por período e por tipo de evento ligado (R6).
 */
@ApplicationScoped
public class SearchDecisionsUseCase {
    private final ProjectRepository projectRepository;
    private final ProjectQueries queries;

    @Inject
    public SearchDecisionsUseCase(ProjectRepository projectRepository, ProjectQueries queries) {
        this.projectRepository = projectRepository;
        this.queries = queries;
    }

    public PageResult<DecisionSearchResult> execute(UUID projectId, UUID ownerId, String term, LocalDate from,
                                                    LocalDate to, EventType eventType, int page, int size) {
        String trimmed = term == null ? "" : term.trim();
        if (trimmed.length() < 2 || trimmed.length() > 100) {
            throw new IllegalArgumentException("A palavra-chave deve ter de 2 a 100 caracteres");
        }
        if (from != null && to != null && to.isBefore(from)) {
            throw new IllegalArgumentException("A data final não pode ser anterior à inicial");
        }
        if (size < 1 || size > 50) {
            throw new IllegalArgumentException("O tamanho da página deve ser de 1 a 50");
        }
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        return queries.searchDecisions(projectId, trimmed, from, to, eventType, Math.max(0, page), size);
    }
}
