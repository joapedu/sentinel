package com.sentinel.core.application.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sentinel.core.adapter.out.memory.InMemoryProjectEventRepository;
import com.sentinel.core.adapter.out.memory.InMemoryProjectRepository;
import com.sentinel.core.domain.common.exception.CollectorUnavailableException;
import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.event.CollectedEvent;
import com.sentinel.core.domain.event.EventCollector;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.project.Project;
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
    }

    private InMemoryProjectRepository projectRepository;
    private InMemoryProjectEventRepository eventRepository;
    private FakeCollector collector;
    private SyncProjectEventsUseCase useCase;
    private SyncAllProjectsUseCase syncAll;
    private UUID ownerId;

    @BeforeEach
    void setUp() {
        projectRepository = new InMemoryProjectRepository();
        eventRepository = new InMemoryProjectEventRepository();
        collector = new FakeCollector();
        IngestEventsUseCase ingest = new IngestEventsUseCase(projectRepository, eventRepository);
        useCase = new SyncProjectEventsUseCase(projectRepository, eventRepository, collector, ingest, LOOKBACK,
                Clock.fixed(NOW, ZoneOffset.UTC));
        syncAll = new SyncAllProjectsUseCase(projectRepository, useCase);
        ownerId = UUID.randomUUID();
    }

    private static CollectedEvent event(EventType type, String id, String updatedAt) {
        Instant updated = Instant.parse(updatedAt);
        return new CollectedEvent(type, id, "Evento " + id, "ana", null, null, updated.minusSeconds(60), updated);
    }

    @Test
    void firstSyncUsesLookbackAndNextSyncIsIncrementalAndIdempotent() {
        Project project = projectRepository.save(Project.create("Sentinel", ownerId, "joapedu/sentinel"));
        collector.response = List.of(
                event(EventType.ISSUE, "1", "2026-11-10T10:00:00Z"),
                event(EventType.COMMIT, "abc", "2026-11-12T10:00:00Z"));

        IngestEventsUseCase.Result first = useCase.execute(project.getId(), ownerId);
        IngestEventsUseCase.Result second = useCase.execute(project.getId(), ownerId);

        assertEquals(NOW.minus(LOOKBACK), collector.sinceCalls.get(0));
        assertEquals(Instant.parse("2026-11-12T10:00:00Z"), collector.sinceCalls.get(1));
        assertEquals(new IngestEventsUseCase.Result(2, 2, 0), first);
        assertEquals(new IngestEventsUseCase.Result(2, 0, 2), second);
        assertEquals(2, eventRepository.size());
    }

    @Test
    void rejectsProjectWithoutRepositoryOrFromAnotherOwner() {
        Project withoutRepo = projectRepository.save(Project.create("Sem repo", ownerId));
        Project other = projectRepository.save(Project.create("Outro", UUID.randomUUID(), "o/r"));

        assertThrows(IllegalArgumentException.class, () -> useCase.execute(withoutRepo.getId(), ownerId));
        assertThrows(ResourceNotFoundException.class, () -> useCase.execute(other.getId(), ownerId));
        assertThrows(ResourceNotFoundException.class, () -> useCase.execute(UUID.randomUUID(), ownerId));
        assertEquals(0, collector.sinceCalls.size());
    }

    @Test
    void propagatesCollectorUnavailableWithoutPersisting() {
        Project project = projectRepository.save(Project.create("Sentinel", ownerId, "o/r"));
        collector.failure = new CollectorUnavailableException("fora do ar", null);

        assertThrows(CollectorUnavailableException.class, () -> useCase.execute(project.getId(), ownerId));
        assertEquals(0, eventRepository.size());
    }

    @Test
    void syncAllContinuesAfterAFailingProject() {
        projectRepository.save(Project.create("A", ownerId, "o/a"));
        projectRepository.save(Project.create("B", ownerId, "o/b"));
        projectRepository.save(Project.create("Sem repo", ownerId));
        collector.failure = new CollectorUnavailableException("fora do ar", null);

        SyncAllProjectsUseCase.Summary summary = syncAll.execute();

        assertEquals(2, summary.projects());
        assertEquals(2, summary.failed());
        assertEquals(2, collector.sinceCalls.size());
    }
}
