package com.sentinel.core.adapter.out.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sentinel.core.auth.User;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.support.TestData;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Repositório de eventos contra o PostgreSQL real (Dev Services), com o esquema criado pelo Flyway. */
@QuarkusTest
class PanacheProjectEventRepositoryTest {

    @Inject
    ProjectEventRepository eventRepository;

    @Inject
    TestData testData;

    private Project project;
    private CodeRepository repository;

    @BeforeEach
    void setUp() {
        User user = testData.user("repo");
        project = testData.project(user, "Repo test");
        repository = testData.repository(project, "o/r");
    }

    private ProjectEvent event(EventType type, String id, String title, EventState state, String updatedAt) {
        Instant updated = Instant.parse(updatedAt);
        return ProjectEvent.create(repository.getId(), type, id, title, null, "Ana", null, state,
                updated.minusSeconds(60), updated);
    }

    @Test
    void upsertWithOnConflictIsIdempotentPerRepositoryTypeAndExternalId() {
        assertTrue(eventRepository.upsert(event(EventType.ISSUE, "7", "Título antigo", EventState.ABERTO, "2026-11-01T10:00:00Z")));
        assertFalse(eventRepository.upsert(event(EventType.ISSUE, "7", "Título novo", EventState.FECHADO, "2026-11-02T10:00:00Z")));
        // Mesmo id externo com outro tipo é outro evento.
        assertTrue(eventRepository.upsert(event(EventType.PULL_REQUEST, "7", "PR", EventState.MESCLADO, "2026-11-01T10:00:00Z")));

        PageResult<ProjectEvent> issues = eventRepository.search(project.getId(), null, EventType.ISSUE, null, null, 0, 10);
        assertEquals(1, issues.totalElements());
        assertEquals("Título novo", issues.items().get(0).getTitle());
        assertEquals(EventState.FECHADO, issues.items().get(0).getState());
    }

    @Test
    void searchFiltersByRepositoryStateAndTextCaseInsensitive() {
        eventRepository.upsert(event(EventType.ISSUE, "1", "Escolher Banco de Dados", EventState.ABERTO, "2026-11-01T10:00:00Z"));
        eventRepository.upsert(event(EventType.COMMIT, "abc123", "feat: flyway", null, "2026-11-02T10:00:00Z"));

        assertEquals(1, eventRepository.search(project.getId(), null, null, null, "banco", 0, 10).totalElements());
        assertEquals(1, eventRepository.search(project.getId(), null, null, null, "ABC", 0, 10).totalElements());
        assertEquals(2, eventRepository.search(project.getId(), null, null, null, "ana", 0, 10).totalElements());
        assertEquals(1, eventRepository.search(project.getId(), null, null, EventState.ABERTO, null, 0, 10).totalElements());
        assertEquals(2, eventRepository.search(project.getId(), repository.getId(), null, null, null, 0, 10).totalElements());
        assertEquals(0, eventRepository.search(project.getId(), UUID.randomUUID(), null, null, null, 0, 10).totalElements());
    }

    @Test
    void findsEventsOnlyInsideTheProject() {
        eventRepository.upsert(event(EventType.ISSUE, "9", "Issue", EventState.ABERTO, "2026-11-01T10:00:00Z"));
        ProjectEvent stored = eventRepository.search(project.getId(), null, null, null, null, 0, 10).items().get(0);

        assertTrue(eventRepository.findByIdAndProjectId(stored.getId(), project.getId()).isPresent());
        assertTrue(eventRepository.findByIdAndProjectId(stored.getId(), UUID.randomUUID()).isEmpty());
        assertEquals(1, eventRepository.findByIdsInProject(List.of(stored.getId(), UUID.randomUUID()), project.getId()).size());
    }
}
