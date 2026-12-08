package com.sentinel.core.adapter.in.scheduler;

import com.sentinel.core.application.event.SyncAllProjectsUseCase;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

/**
 * Atualização periódica do histórico de todos os projetos com repositório GitHub.
 *
 * <p>O intervalo vem de {@code sentinel.sync.interval}; o valor {@code off} desliga o agendamento
 * (testes e ambientes sem o serviço coletor).
 */
@ApplicationScoped
public class ScheduledProjectSync {

    private static final Logger LOG = Logger.getLogger(ScheduledProjectSync.class);

    @Inject
    SyncAllProjectsUseCase syncAllProjectsUseCase;

    @Scheduled(
            identity = "project-sync",
            every = "${sentinel.sync.interval:5m}",
            delayed = "${sentinel.sync.initial-delay:30s}",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void syncAll() {
        SyncAllProjectsUseCase.Summary summary = syncAllProjectsUseCase.execute();
        LOG.infof("Sincronização periódica: %d projeto(s), %d falha(s), %d evento(s) novo(s), %d atualizado(s)",
                summary.projects(), summary.failed(), summary.created(), summary.updated());
    }
}
