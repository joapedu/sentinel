package com.sentinel.core.domain.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Regras de carga do evento (Entrega 2, "Problemas da fonte"). */
class ProjectEventTest {

    private static final UUID REPOSITORY = UUID.randomUUID();
    private static final Instant OCCURRED = Instant.parse("2026-11-01T10:00:00Z");

    @Test
    void createsEventTrimmingFieldsAndDefaultingSourceUpdatedAt() {
        ProjectEvent event = ProjectEvent.create(
                REPOSITORY, EventType.ISSUE, " 42 ", "  Escolher banco  ", "  ", "ana", "u", EventState.ABERTO,
                OCCURRED, null);

        assertNotNull(event.getId());
        assertEquals("42", event.getExternalId());
        assertEquals("Escolher banco", event.getTitle());
        assertNull(event.getDescription(), "descrição vazia vira nula");
        assertEquals(OCCURRED, event.getSourceUpdatedAt());
        assertNotNull(event.getCreatedAt());
    }

    @Test
    void emptyTitleBecomesUntitledAndCommitsHaveNoState() {
        ProjectEvent commit = ProjectEvent.create(REPOSITORY, EventType.COMMIT, "abc", "", null, null, null,
                EventState.ABERTO, OCCURRED, null);

        assertEquals("(sem título)", commit.getTitle());
        assertNull(commit.getState());
    }

    @Test
    void rejectsMissingRequiredFieldsAndInvalidStates() {
        assertThrows(IllegalArgumentException.class, () -> ProjectEvent.create(
                REPOSITORY, null, "1", "t", null, null, null, EventState.ABERTO, OCCURRED, null));
        assertThrows(IllegalArgumentException.class, () -> ProjectEvent.create(
                REPOSITORY, EventType.ISSUE, " ", "t", null, null, null, EventState.ABERTO, OCCURRED, null));
        assertThrows(IllegalArgumentException.class, () -> ProjectEvent.create(
                REPOSITORY, EventType.ISSUE, "1", "t", null, null, null, EventState.ABERTO, null, null));
        assertThrows(IllegalArgumentException.class, () -> ProjectEvent.create(
                REPOSITORY, EventType.ISSUE, "1", "t", null, null, null, null, OCCURRED, null),
                "issue sem estado");
        assertThrows(IllegalArgumentException.class, () -> ProjectEvent.create(
                REPOSITORY, EventType.ISSUE, "1", "t", null, null, null, EventState.MESCLADO, OCCURRED, null),
                "só PR pode estar mesclado");
    }

    @Test
    void convertsSourceStatesAndFilters() {
        assertEquals(EventState.ABERTO, EventState.fromSource("open"));
        assertEquals(EventState.FECHADO, EventState.fromSource("closed"));
        assertEquals(EventState.MESCLADO, EventState.fromSource("merged"));
        assertNull(EventState.fromSource(""));
        assertEquals(EventState.MESCLADO, EventState.fromFilter("mesclado"));
        assertThrows(IllegalArgumentException.class, () -> EventState.fromFilter("rascunho"));
    }

    @Test
    void parsesEventTypeFromQueryString() {
        assertEquals(EventType.PULL_REQUEST, EventType.fromString(" pull_request "));
        assertNull(EventType.fromString(""));
        assertThrows(IllegalArgumentException.class, () -> EventType.fromString("EPIC"));
    }
}
