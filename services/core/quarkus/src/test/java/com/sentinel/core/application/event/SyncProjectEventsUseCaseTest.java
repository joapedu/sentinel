package com.sentinel.core.application.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sentinel.core.adapter.out.memory.InMemoryCodeRepositoryRepository;
import com.sentinel.core.adapter.out.memory.InMemoryProjectEventRepository;
import com.sentinel.core.adapter.out.memory.InMemoryProjectRepository;
import com.sentinel.core.domain.common.exception.CollectorUnavailableException;
import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.common.exception.SyncInProgressException;
import com.sentinel.core.domain.event.CollectedEvent;
import com.sentinel.core.domain.event.EventCollector;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.domain.repository.RepositoryInfo;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SyncProjectEventsUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final Duration LOOKBACK = Duration.ofDays(30);

    /** Coletor falso que registra as chamadas e devolve uma resposta programada. */
    private static final class FakeCollector implements EventCollector {
        final List<Instant> sinceCalls = new ArrayList<>();
        List<CollectedEvent> response = List.of();
        RuntimeException failure;

        @Override
        public List<CollectedEvent> collect(String repository, Instant since) {
            sinceCalls.add(since);
            if (failure != null) {
                throw failure;
            }
            return response;
        }

        @Override
        public RepositoryInfo describe(String repository) {
            return new RepositoryInfo(repository, "https://github.com/" + repository, false, "main");
        }
    }

    private InMemoryProjectRepository projectRepository;
    private InMemoryCodeRepositoryRepository codeRepositoryRepository;
    private InMemoryProjectEventRepository eventRepository;
    private FakeCollector collector;
    private UUID ownerId;

    @BeforeEach
    void setUp() {
        projectRepository = new InMemoryProjectRepository();
        codeRepositoryRepository = new InMemoryCodeRepositoryRepository();
        eventRepository = new InMemoryProjectEventRepository(codeRepositoryRepository::projectOf);
        collector = new FakeCollector();
        ownerId = UUID.randomUUID();
    }

    private SyncProjectEventsUseCase useCase(Duration minInterval) {
        return useCase(minInterval, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private SyncProjectEventsUseCase useCase(Duration minInterval, Clock clock) {
        IngestEventsUseCase ingest = new IngestEventsUseCase(codeRepositoryRepository, eventRepository);
        return new SyncProjectEventsUseCase(projectRepository, codeRepositoryRepository, collector, ingest, LOOKBACK,
                minInterval, clock);
    }

    private Project projectWithRepo(String name, String repo) {
        Project project = projectRepository.save(Project.create(name, ownerId));
        String[] parts = repo.split("/");
        codeRepositoryRepository.save(CodeRepository.create(project.getId(), parts[0], parts[1], null));
        return project;
    }

    private static CollectedEvent event(EventType type, String id, EventState state, String updatedAt) {
        Instant updated = Instant.parse(updatedAt);
        return new CollectedEvent(type, id, "Evento " + id, null, "ana", null, state, updated.minusSeconds(60), updated);
    }

    @Test
    void firstSyncUsesLookbackAndNextSyncStartsFromLastSync() {
        Project project = projectWithRepo("Sentinel", "joapedu/sentinel");
        collector.response = List.of(
                event(EventType.ISSUE, "1", EventState.ABERTO, "2026-11-10T10:00:00Z"),
                event(EventType.COMMIT, "abc", null, "2026-11-12T10:00:00Z"));
        SyncProjectEventsUseCase useCase = useCase(Duration.ZERO);

        IngestEventsUseCase.Result first = useCase.execute(project.getId(), ownerId);
        IngestEventsUseCase.Result second = useCase.execute(project.getId(), ownerId);

        assertEquals(NOW.minus(LOOKBACK), collector.sinceCalls.get(0));
        assertEquals(NOW, collector.sinceCalls.get(1), "a segunda coleta parte de last_synced_at");
        assertEquals(new IngestEventsUseCase.Result(2, 2, 0), first);
        assertEquals(new IngestEventsUseCase.Result(2, 0, 2), second);
        assertEquals(2, eventRepository.size());
        assertTrue(codeRepositoryRepository.syncRecords().stream().allMatch(InMemoryCodeRepositoryRepository.SyncRecord::success));
    }

    @Test
    void invalidEventsAreDiscardedAndCounted() {
        Project project = projectWithRepo("Sentinel", "o/r");
        collector.response = List.of(
                event(EventType.ISSUE, "1", EventState.ABERTO, "2026-11-10T10:00:00Z"),
                event(EventType.ISSUE, "2", null, "2026-11-10T10:00:00Z"));

        IngestEventsUseCase.Result result = useCase(Duration.ZERO).execute(project.getId(), ownerId);

        assertEquals(1, result.created());
        assertEquals(1, codeRepositoryRepository.syncRecords().get(0).summary().discarded());
    }

    @Test
    void secondSyncInsideMinimumIntervalIsRejected() {
        Project project = projectWithRepo("Sentinel", "o/r");
        // O repositório em memória compara com o relógio real, então aqui o caso de uso também usa o real.
        SyncProjectEventsUseCase useCase = useCase(Duration.ofHours(1), Clock.systemUTC());
        useCase.execute(project.getId(), ownerId);

        assertThrows(SyncInProgressException.class, () -> useCase.execute(project.getId(), ownerId));
    }

    @Test
    void rejectsProjectWithoutRepositoryOrFromAnotherOwner() {
        Project withoutRepo = projectRepository.save(Project.create("Sem repo", ownerId));
        Project other = projectRepository.save(Project.create("Outro", UUID.randomUUID()));
        SyncProjectEventsUseCase useCase = useCase(Duration.ZERO);

        assertThrows(IllegalArgumentException.class, () -> useCase.execute(withoutRepo.getId(), ownerId));
        assertThrows(ResourceNotFoundException.class, () -> useCase.execute(other.getId(), ownerId));
        assertThrows(ResourceNotFoundException.class, () -> useCase.execute(UUID.randomUUID(), ownerId));
        assertEquals(0, collector.sinceCalls.size());
    }

    @Test
    void collectorFailureIsRecordedAndPropagatedWithoutPersisting() {
        Project project = projectWithRepo("Sentinel", "o/r");
        collector.failure = new CollectorUnavailableException("fora do ar", null);

        assertThrows(CollectorUnavailableException.class, () -> useCase(Duration.ZERO).execute(project.getId(), ownerId));
        assertEquals(0, eventRepository.size());
        assertFalse(codeRepositoryRepository.syncRecords().get(0).success());
        assertEquals("fora do ar", codeRepositoryRepository.syncRecords().get(0).reason());
    }

    @Test
    void syncAllContinuesAfterAFailingRepository() {
        projectWithRepo("A", "o/a");
        projectWithRepo("B", "o/b");
        projectRepository.save(Project.create("Sem repo", ownerId));
        collector.failure = new CollectorUnavailableException("fora do ar", null);

        SyncAllProjectsUseCase.Summary summary =
                new SyncAllProjectsUseCase(codeRepositoryRepository, useCase(Duration.ZERO)).execute();

        assertEquals(2, summary.repositories());
        assertEquals(2, summary.failed());
        assertEquals(2, collector.sinceCalls.size());
    }
}
