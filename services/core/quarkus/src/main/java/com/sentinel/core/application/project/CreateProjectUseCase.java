package com.sentinel.core.application.project;

import com.sentinel.core.application.repository.LinkRepositoryUseCase;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.project.ProjectRepository;
import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.domain.repository.CodeRepositoryRepository;
import com.sentinel.core.domain.repository.RepositoryInfo;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.UUID;

/**
 * A4 criar_projeto — o nome não se repete entre os projetos do mesmo dono (índice único no banco)
 * e a criação entra no histórico por trigger. Se vier {@code githubRepo}, o repositório é
 * validado no GitHub ANTES de gravar o projeto (A5), para uma falha externa não deixar projeto pela metade.
 */
@ApplicationScoped
public class CreateProjectUseCase {
    private final ProjectRepository projectRepository;
    private final CodeRepositoryRepository codeRepositoryRepository;
    private final LinkRepositoryUseCase linkRepositoryUseCase;

    @Inject
    public CreateProjectUseCase(ProjectRepository projectRepository,
                                CodeRepositoryRepository codeRepositoryRepository,
                                LinkRepositoryUseCase linkRepositoryUseCase) {
        this.projectRepository = projectRepository;
        this.codeRepositoryRepository = codeRepositoryRepository;
        this.linkRepositoryUseCase = linkRepositoryUseCase;
    }

    public Project execute(UUID ownerId, String name, String description, String githubRepo) {
        RepositoryInfo info = null;
        if (githubRepo != null && !githubRepo.isBlank()) {
            String[] parts = githubRepo.trim().split("/", 2);
            if (parts.length != 2) {
                throw new IllegalArgumentException("Use o formato owner/repo");
            }
            info = linkRepositoryUseCase.validate(null, parts[0], parts[1]);
        }
        Project project = projectRepository.save(Project.createWithDescription(name.trim(), ownerId, description));
        if (info != null) {
            codeRepositoryRepository.save(CodeRepository.create(project.getId(), info.owner(), info.name(), info.htmlUrl()));
        }
        return project;
    }
}
