package com.sentinel.core.application.event;

import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.common.exception.SyncInProgressException;
import com.sentinel.core.domain.event.CollectedEvent;
import com.sentinel.core.domain.event.EventCollector;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.project.ProjectRepository;
import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.domain.repository.CodeRepositoryRepository;
import com.sentinel.core.domain.repository.SyncLease;
import com.sentinel.core.domain.repository.SyncSummary;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * A6 sincronizar_repositorio.
 *
 * <ol>
 *   <li>trava o repositório no banco (só uma sincronização por vez, intervalo mínimo entre elas);</li>
 *   <li>pede ao coletor (gRPC, com prazo) o que mudou desde {@code last_synced_at} — fora de transação;</li>
 *   <li>grava em lotes de {@value #BATCH_SIZE}, cada lote numa transação, com upsert idempotente;</li>
 *   <li>fecha: atualiza {@code last_synced_at}, libera a trava e grava o histórico (sucesso ou falha).</li>
 * </ol>
 * Se falhar no meio, {@code last_synced_at} não muda, então a próxima rodada busca de novo a partir
 * do mesmo ponto, e o upsert impede duplicar o que já tinha entrado.
 */
@ApplicationScoped
public class SyncProjectEventsUseCase {

    static final int BATCH_SIZE = 100;

    private final ProjectRepository projectRepository;
    private final CodeRepositoryRepository codeRepositoryRepository;
    private final EventCollector collector;
    private final IngestEventsUseCase ingestEventsUseCase;
    private final Duration initialLookback;
    private final Duration minInterval;
    private final Clock clock;

    @Inject
    public SyncProjectEventsUseCase(
            ProjectRepository projectRepository,
            CodeRepositoryRepository codeRepositoryRepository,
            EventCollector collector,
            IngestEventsUseCase ingestEventsUseCase,
            @ConfigProperty(name = "sentinel.sync.initial-lookback", defaultValue = "P30D") Duration initialLookback,
            @ConfigProperty(name = "sentinel.sync.min-interval", defaultValue = "10m") Duration minInterval
    ) {
        this(projectRepository, codeRepositoryRepository, collector, ingestEventsUseCase, initialLookback,
                minInterval, Clock.systemUTC());
    }

    SyncProjectEventsUseCase(
            ProjectRepository projectRepository,
            CodeRepositoryRepository codeRepositoryRepository,
            EventCollector collector,
            IngestEventsUseCase ingestEventsUseCase,
            Duration initialLookback,
            Duration minInterval,
            Clock clock
    ) {
        this.projectRepository = projectRepository;
        this.codeRepositoryRepository = codeRepositoryRepository;
        this.collector = collector;
        this.ingestEventsUseCase = ingestEventsUseCase;
        this.initialLookback = initialLookback;
        this.minInterval = minInterval;
        this.clock = clock;
    }

    /** Sincroniza todos os repositórios de um projeto do usuário. */
    public IngestEventsUseCase.Result execute(UUID projectId, UUID ownerId) {
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        List<CodeRepository> repositories = codeRepositoryRepository.findByProjectId(projectId);
        if (repositories.isEmpty()) {
            throw new IllegalArgumentException("O projeto não tem repositório GitHub vinculado");
        }
        IngestEventsUseCase.Result total = new IngestEventsUseCase.Result(0, 0, 0);
        for (CodeRepository repository : repositories) {
            total = total.plus(sync(repository));
        }
        return total;
    }

    /** Sincroniza um repositório de um projeto do usuário. */
    public IngestEventsUseCase.Result execute(UUID projectId, UUID repositoryId, UUID ownerId) {
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        CodeRepository repository = codeRepositoryRepository.findByIdAndProjectId(repositoryId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Repositório não encontrado com id: " + repositoryId));
        return sync(repository);
    }

    /** Sincroniza um repositório qualquer (usado também pelo agendador). */
    public IngestEventsUseCase.Result sync(CodeRepository repository) {
        SyncLease lease = codeRepositoryRepository.tryStartSync(repository.getId(), minInterval)
                .orElseThrow(() -> new SyncInProgressException(repository.fullName()));
        Instant startedAt = clock.instant();
        Instant since = lease.lastSyncedAt() != null ? lease.lastSyncedAt() : startedAt.minus(initialLookback);
        try {
            List<CollectedEvent> collected = collector.collect(repository.fullName(), since);
            List<ProjectEvent> events = new ArrayList<>(collected.size());
            int discarded = 0;
            for (CollectedEvent item : collected) {
                try {
                    events.add(item.toProjectEvent(repository.getId()));
                } catch (IllegalArgumentException invalid) {
                    discarded++;
                }
            }
            IngestEventsUseCase.Result total = new IngestEventsUseCase.Result(0, 0, 0);
            for (int start = 0; start < events.size(); start += BATCH_SIZE) {
                List<ProjectEvent> batch = events.subList(start, Math.min(start + BATCH_SIZE, events.size()));
                total = total.plus(ingestEventsUseCase.execute(repository.getId(), batch));
            }
            codeRepositoryRepository.finishSync(repository.getId(), startedAt,
                    new SyncSummary(collected.size(), total.created(), total.updated(), discarded));
            return total;
        } catch (RuntimeException e) {
            codeRepositoryRepository.failSync(repository.getId(), e.getMessage());
            throw e;
        }
    }
}
