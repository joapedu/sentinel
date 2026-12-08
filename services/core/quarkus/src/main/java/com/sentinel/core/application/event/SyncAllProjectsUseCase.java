package com.sentinel.core.application.event;

import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.domain.repository.CodeRepositoryRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

/** Sincroniza todos os repositórios vinculados. A falha de um não interrompe os demais. */
@ApplicationScoped
public class SyncAllProjectsUseCase {

    private static final Logger LOG = Logger.getLogger(SyncAllProjectsUseCase.class);

    public record Summary(int repositories, int failed, int created, int updated) {
    }

    private final CodeRepositoryRepository codeRepositoryRepository;
    private final SyncProjectEventsUseCase syncProjectEventsUseCase;

    @Inject
    public SyncAllProjectsUseCase(CodeRepositoryRepository codeRepositoryRepository,
                                  SyncProjectEventsUseCase syncProjectEventsUseCase) {
        this.codeRepositoryRepository = codeRepositoryRepository;
        this.syncProjectEventsUseCase = syncProjectEventsUseCase;
    }

    public Summary execute() {
        int repositories = 0;
        int failed = 0;
        int created = 0;
        int updated = 0;
        for (CodeRepository repository : codeRepositoryRepository.findAll()) {
            repositories++;
            try {
                IngestEventsUseCase.Result result = syncProjectEventsUseCase.sync(repository);
                created += result.created();
                updated += result.updated();
            } catch (RuntimeException e) {
                failed++;
                LOG.warnf("Falha ao sincronizar %s: %s", repository.fullName(), e.getMessage());
            }
        }
        return new Summary(repositories, failed, created, updated);
    }
}
