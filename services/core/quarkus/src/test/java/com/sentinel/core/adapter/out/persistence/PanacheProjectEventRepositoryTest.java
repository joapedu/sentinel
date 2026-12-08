package com.sentinel.core.adapter.out.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sentinel.core.auth.User;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.project.ProjectRepository;
import io.quarkus.elytron.security.common.BcryptUtil;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Repositório de eventos contra o PostgreSQL real (Dev Services), com o esquema criado pelo Flyway. */
@QuarkusTest
class PanacheProjectEventRepositoryTest {

    @Inject
    ProjectEventRepository eventRepository;

    @Inject
    ProjectRepository projectRepository;

    private UUID projectId;

    @BeforeEach
    @Transactional
    void setUp() {
        User user = new User();
        user.email = "repo-" + UUID.randomUUID() + "@example.com";
        user.passwordHash = BcryptUtil.bcryptHash("strong-pass-1234");
        user.active = true;
        user.persist();
        projectId = projectRepository.save(Project.create("Repo test", user.id, "o/r")).getId();
    }

    private ProjectEvent event(EventType type, String id, String title, String updatedAt) {
        Instant updated = Instant.parse(updatedAt);
        return ProjectEvent.create(projectId, type, id, title, "Ana", null, null, updated.minusSeconds(60), updated);
    }

    @Test
    void upsertIsIdempotentPerProjectTypeAndExternalId() {
        assertTrue(eventRepository.upsert(event(EventType.ISSUE, "7", "Título antigo", "2026-11-01T10:00:00Z")));
        assertFalse(eventRepository.upsert(event(EventType.ISSUE, "7", "Título novo", "2026-11-02T10:00:00Z")));
        // Mesmo id externo com outro tipo é outro evento.
        assertTrue(eventRepository.upsert(event(EventType.PULL_REQUEST, "7", "PR", "2026-11-01T10:00:00Z")));

        PageResult<ProjectEvent> issues = eventRepository.search(projectId, EventType.ISSUE, null, 0, 10);
        assertEquals(1, issues.totalElements());
        assertEquals("Título novo", issues.items().get(0).getTitle());
    }

    @Test
    void searchIsCaseInsensitiveOverTitleAuthorAndExternalId() {
        eventRepository.upsert(event(EventType.ISSUE, "1", "Escolher Banco de Dados", "2026-11-01T10:00:00Z"));
        eventRepository.upsert(event(EventType.COMMIT, "abc123", "feat: flyway", "2026-11-02T10:00:00Z"));

        assertEquals(1, eventRepository.search(projectId, null, "banco", 0, 10).totalElements());
        assertEquals(1, eventRepository.search(projectId, null, "ABC", 0, 10).totalElements());
        assertEquals(2, eventRepository.search(projectId, null, "ana", 0, 10).totalElements());
        assertEquals(0, eventRepository.search(projectId, null, "inexistente", 0, 10).totalElements());
    }

    @Test
    void lastSourceUpdatedAtIsTheMaximum() {
        assertTrue(eventRepository.findLastSourceUpdatedAt(projectId).isEmpty());

        eventRepository.upsert(event(EventType.ISSUE, "1", "a", "2026-11-03T10:00:00Z"));
        eventRepository.upsert(event(EventType.COMMIT, "c", "b", "2026-11-01T10:00:00Z"));

        assertEquals(Instant.parse("2026-11-03T10:00:00Z"), eventRepository.findLastSourceUpdatedAt(projectId).orElseThrow());
    }
}
