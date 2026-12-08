package com.sentinel.core.domain.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProjectEventTest {

    private static final UUID PROJECT = UUID.randomUUID();
    private static final Instant OCCURRED = Instant.parse("2026-11-01T10:00:00Z");

    @Test
    void createsEventTrimmingFieldsAndDefaultingSourceUpdatedAt() {
        ProjectEvent event = ProjectEvent.create(
                PROJECT, EventType.ISSUE, " 42 ", "  Escolher banco  ", "ana", "u", "open", OCCURRED, null);

        assertNotNull(event.getId());
        assertEquals("42", event.getExternalId());
        assertEquals("Escolher banco", event.getTitle());
        assertEquals(OCCURRED, event.getSourceUpdatedAt());
        assertNotNull(event.getCreatedAt());
    }

    @Test
    void rejectsMissingRequiredFields() {
        assertThrows(IllegalArgumentException.class,
                () -> ProjectEvent.create(PROJECT, null, "1", "t", null, null, null, OCCURRED, null));
        assertThrows(IllegalArgumentException.class,
                () -> ProjectEvent.create(PROJECT, EventType.COMMIT, " ", "t", null, null, null, OCCURRED, null));
        assertThrows(IllegalArgumentException.class,
                () -> ProjectEvent.create(PROJECT, EventType.COMMIT, "abc", "", null, null, null, OCCURRED, null));
        assertThrows(IllegalArgumentException.class,
                () -> ProjectEvent.create(PROJECT, EventType.COMMIT, "abc", "t", null, null, null, null, null));
    }

    @Test
    void parsesEventTypeFromQueryString() {
        assertEquals(EventType.PULL_REQUEST, EventType.fromString(" pull_request "));
        assertNull(EventType.fromString(""));
        assertThrows(IllegalArgumentException.class, () -> EventType.fromString("EPIC"));
    }
}
