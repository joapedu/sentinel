package com.sentinel.core.application.project;

import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.project.ProjectRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.UUID;

@ApplicationScoped
public class CreateProjectUseCase {
    private final ProjectRepository projectRepository;

    @Inject
    public CreateProjectUseCase(ProjectRepository projectRepository) {
        this.projectRepository = projectRepository;
    }

    public Project execute(UUID ownerId, String name, String githubRepo) {
        String repo = githubRepo == null || githubRepo.isBlank() ? null : githubRepo.trim();
        return projectRepository.save(Project.create(name.trim(), ownerId, repo));
    }
}
