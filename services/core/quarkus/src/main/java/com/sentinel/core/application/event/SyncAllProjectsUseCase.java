package com.sentinel.core.application.event;

import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.project.ProjectRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

/** Sincroniza todos os projetos com repositório GitHub. A falha de um projeto não interrompe os demais. */
@ApplicationScoped
public class SyncAllProjectsUseCase {

    private static final Logger LOG = Logger.getLogger(SyncAllProjectsUseCase.class);

    public record Summary(int projects, int failed, int created, int updated) {
    }

    private final ProjectRepository projectRepository;
    private final SyncProjectEventsUseCase syncProjectEventsUseCase;

    @Inject
    public SyncAllProjectsUseCase(ProjectRepository projectRepository, SyncProjectEventsUseCase syncProjectEventsUseCase) {
        this.projectRepository = projectRepository;
        this.syncProjectEventsUseCase = syncProjectEventsUseCase;
    }

    public Summary execute() {
        int projects = 0;
        int failed = 0;
        int created = 0;
        int updated = 0;
        for (Project project : projectRepository.findAllWithGithubRepo()) {
            projects++;
            try {
                IngestEventsUseCase.Result result = syncProjectEventsUseCase.sync(project);
                created += result.created();
                updated += result.updated();
            } catch (RuntimeException e) {
                failed++;
                LOG.warnf("Falha ao sincronizar o projeto %s (%s): %s",
                        project.getId(), project.getGithubRepo(), e.getMessage());
            }
        }
        return new Summary(projects, failed, created, updated);
    }
}
