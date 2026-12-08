package com.sentinel.core.application.project;

import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.decision.TechnicalDecisionRepository;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.project.ProjectRepository;
import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.domain.repository.CodeRepositoryRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * C6 listar_projetos — projetos do usuário com a quantidade de repositórios e de decisões.
 * Duas consultas agregadas por página (e não uma por projeto), para evitar o problema N+1.
 */
@ApplicationScoped
public class ProjectOverviewUseCase {
    private final ProjectRepository projectRepository;
    private final CodeRepositoryRepository codeRepositoryRepository;
    private final TechnicalDecisionRepository decisionRepository;

    @Inject
    public ProjectOverviewUseCase(ProjectRepository projectRepository,
                                  CodeRepositoryRepository codeRepositoryRepository,
                                  TechnicalDecisionRepository decisionRepository) {
        this.projectRepository = projectRepository;
        this.codeRepositoryRepository = codeRepositoryRepository;
        this.decisionRepository = decisionRepository;
    }

    public PageResult<ProjectOverview> list(UUID ownerId, String nameFilter, int page, int size) {
        int sanitizedPage = Math.max(0, page);
        int sanitizedSize = (size <= 0 || size > 100) ? 10 : size;
        PageResult<Project> projects = projectRepository.findByOwnerIdPaged(ownerId, nameFilter, sanitizedPage,
                sanitizedSize);
        List<UUID> ids = projects.items().stream().map(Project::getId).toList();
        Map<UUID, List<CodeRepository>> repositories = codeRepositoryRepository.findByProjectIds(ids).stream()
                .collect(Collectors.groupingBy(CodeRepository::getProjectId));
        Map<UUID, Long> decisions = decisionRepository.countByProjectIds(ids);
        List<ProjectOverview> items = projects.items().stream()
                .map(p -> new ProjectOverview(p, repositories.getOrDefault(p.getId(), List.of()),
                        decisions.getOrDefault(p.getId(), 0L)))
                .toList();
        return new PageResult<>(items, projects.page(), projects.size(), projects.totalElements(),
                projects.totalPages());
    }

    public ProjectOverview get(UUID projectId, UUID ownerId) {
        Project project = projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        return of(project);
    }

    public ProjectOverview of(Project project) {
        List<UUID> ids = List.of(project.getId());
        return new ProjectOverview(project, codeRepositoryRepository.findByProjectId(project.getId()),
                decisionRepository.countByProjectIds(ids).getOrDefault(project.getId(), 0L));
    }
}
