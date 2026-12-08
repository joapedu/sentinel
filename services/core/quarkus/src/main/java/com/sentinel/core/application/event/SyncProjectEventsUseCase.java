package com.sentinel.core.application.event;

import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.event.EventCollector;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.project.ProjectRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Sincroniza o histórico de um projeto: pede ao coletor os eventos alterados desde a última
 * sincronização e os persiste de forma idempotente.
 *
 * <p>A chamada ao coletor fica fora de transação: a espera pela rede não segura conexão com o banco.
 */
@ApplicationScoped
public class SyncProjectEventsUseCase {

    private final ProjectRepository projectRepository;
    private final ProjectEventRepository eventRepository;
    private final EventCollector collector;
    private final IngestEventsUseCase ingestEventsUseCase;
    private final Duration initialLookback;
    private final Clock clock;

    @Inject
    public SyncProjectEventsUseCase(
            ProjectRepository projectRepository,
            ProjectEventRepository eventRepository,
            EventCollector collector,
            IngestEventsUseCase ingestEventsUseCase,
            @ConfigProperty(name = "sentinel.sync.initial-lookback", defaultValue = "P30D") Duration initialLookback
    ) {
        this(projectRepository, eventRepository, collector, ingestEventsUseCase, initialLookback, Clock.systemUTC());
    }

    SyncProjectEventsUseCase(
            ProjectRepository projectRepository,
            ProjectEventRepository eventRepository,
            EventCollector collector,
            IngestEventsUseCase ingestEventsUseCase,
            Duration initialLookback,
            Clock clock
    ) {
        this.projectRepository = projectRepository;
        this.eventRepository = eventRepository;
        this.collector = collector;
        this.ingestEventsUseCase = ingestEventsUseCase;
        this.initialLookback = initialLookback;
        this.clock = clock;
    }

    /** Sincroniza um projeto do usuário autenticado. */
    public IngestEventsUseCase.Result execute(UUID projectId, UUID ownerId) {
        Project project = projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        return sync(project);
    }

    /** Sincroniza um projeto qualquer (usado pelo agendador). */
    public IngestEventsUseCase.Result sync(Project project) {
        String repository = project.getGithubRepo();
        if (repository == null || repository.isBlank()) {
            throw new IllegalArgumentException("O projeto não tem repositório GitHub configurado");
        }
        Instant since = eventRepository.findLastSourceUpdatedAt(project.getId())
                .orElseGet(() -> clock.instant().minus(initialLookback));

        List<ProjectEvent> events = collector.collect(repository, since).stream()
                .map(e -> e.toProjectEvent(project.getId()))
                .toList();
        return ingestEventsUseCase.execute(project.getId(), events);
    }
}
