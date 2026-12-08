package com.sentinel.core.domain.event;

import java.time.Instant;
import java.util.UUID;

/** Evento devolvido por um coletor externo, ainda sem projeto associado. */
public record CollectedEvent(
        EventType type,
        String externalId,
        String title,
        String author,
        String url,
        String state,
        Instant occurredAt,
        Instant sourceUpdatedAt
) {
    public ProjectEvent toProjectEvent(UUID projectId) {
        return ProjectEvent.create(projectId, type, externalId, title, author, url, state, occurredAt, sourceUpdatedAt);
    }
}
