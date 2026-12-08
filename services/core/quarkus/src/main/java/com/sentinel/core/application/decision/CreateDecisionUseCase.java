package com.sentinel.core.application.decision;

import com.sentinel.core.domain.common.exception.BusinessRuleViolationException;
import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.decision.DecisionStatus;
import com.sentinel.core.domain.decision.TechnicalDecision;
import com.sentinel.core.domain.decision.TechnicalDecisionRepository;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import com.sentinel.core.domain.project.ProjectRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * A7 registrar_decisao — é por onde o conhecimento entra no sistema. Decisão, vínculos com os
 * eventos (0 a {@value #MAX_EVENTS}, sem repetição, todos do mesmo projeto) e histórico são
 * gravados na mesma transação: se um evento for inválido, nada é gravado.
 */
@ApplicationScoped
public class CreateDecisionUseCase {
    static final int MAX_EVENTS = 50;

    private final ProjectRepository projectRepository;
    private final TechnicalDecisionRepository decisionRepository;
    private final ProjectEventRepository eventRepository;

    @Inject
    public CreateDecisionUseCase(
            ProjectRepository projectRepository,
            TechnicalDecisionRepository decisionRepository,
            ProjectEventRepository eventRepository
    ) {
        this.projectRepository = projectRepository;
        this.decisionRepository = decisionRepository;
        this.eventRepository = eventRepository;
    }

    public TechnicalDecision execute(
            UUID projectId,
            UUID ownerId,
            String title,
            String description,
            DecisionStatus status,
            String author,
            LocalDate decisionDate
    ) {
        return execute(projectId, ownerId, title, null, description, status, author, decisionDate, List.of());
    }

    public TechnicalDecision execute(
            UUID projectId,
            UUID ownerId,
            String title,
            String context,
            String description,
            DecisionStatus status,
            String author,
            LocalDate decisionDate,
            List<UUID> eventIds
    ) {
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));

        List<UUID> requested = eventIds == null ? List.of() : eventIds;
        Set<UUID> unique = new LinkedHashSet<>(requested);
        if (unique.size() != requested.size()) {
            throw new BusinessRuleViolationException("eventIds", "A lista de eventos tem itens repetidos");
        }
        if (unique.size() > MAX_EVENTS) {
            throw new BusinessRuleViolationException("eventIds", "No máximo " + MAX_EVENTS + " eventos por decisão");
        }
        if (!unique.isEmpty()) {
            Set<UUID> found = eventRepository.findByIdsInProject(unique, projectId).stream()
                    .map(ProjectEvent::getId)
                    .collect(Collectors.toSet());
            for (UUID id : unique) {
                if (!found.contains(id)) {
                    throw new BusinessRuleViolationException("eventIds",
                            "O evento " + id + " não existe ou não pertence a este projeto");
                }
            }
        }

        TechnicalDecision decision = TechnicalDecision.create(
                projectId,
                title.trim(),
                context,
                description.trim(),
                status,
                author.trim(),
                decisionDate
        );
        return unique.isEmpty() ? decisionRepository.save(decision) : decisionRepository.saveWithLinks(decision, unique);
    }
}
