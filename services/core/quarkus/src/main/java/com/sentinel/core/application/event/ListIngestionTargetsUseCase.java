package com.sentinel.core.application.event;

import com.sentinel.core.domain.event.ProjectEventRepository;
import com.sentinel.core.domain.project.ProjectRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class ListIngestionTargetsUseCase {
    public record Target(UUID projectId, String githubRepo, Instant lastSyncedAt) {
    }

    private final ProjectRepository projectRepository;
    private final ProjectEventRepository eventRepository;

    @Inject
    public ListIngestionTargetsUseCase(ProjectRepository projectRepository, ProjectEventRepository eventRepository) {
        this.projectRepository = projectRepository;
        this.eventRepository = eventRepository;
    }

    public List<Target> execute() {
        return projectRepository.findAllWithGithubRepo().stream()
                .map(p -> new Target(
                        p.getId(),
                        p.getGithubRepo(),
                        eventRepository.findLastSourceUpdatedAt(p.getId()).orElse(null)))
                .toList();
    }
}
