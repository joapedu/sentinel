package com.sentinel.core.application.query;

import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.history.HistoryAction;
import com.sentinel.core.domain.history.HistoryEntry;
import com.sentinel.core.domain.history.ProjectHistoryRepository;
import com.sentinel.core.domain.project.ProjectRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

/** C3 linha_do_tempo_projeto — as ações do projeto, da mais recente para a mais antiga (R7). */
@ApplicationScoped
public class ProjectTimelineUseCase {
    private final ProjectRepository projectRepository;
    private final ProjectHistoryRepository historyRepository;

    @Inject
    public ProjectTimelineUseCase(ProjectRepository projectRepository, ProjectHistoryRepository historyRepository) {
        this.projectRepository = projectRepository;
        this.historyRepository = historyRepository;
    }

    public PageResult<HistoryEntry> execute(UUID projectId, UUID ownerId, LocalDate from, LocalDate to,
                                            Set<HistoryAction> actions, int page, int size) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new IllegalArgumentException("A data final não pode ser anterior à inicial");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("O tamanho da página deve ser de 1 a 100");
        }
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        Instant start = from == null ? null : from.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant endExclusive = to == null ? null : to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        return historyRepository.findByProject(projectId, start, endExclusive, actions, Math.max(0, page), size);
    }
}
