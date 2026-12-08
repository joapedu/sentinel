package com.sentinel.core.domain.event;

import java.time.Instant;
import java.util.UUID;

/** Evento devolvido por um coletor externo, ainda sem repositório associado. */
public record CollectedEvent(
        EventType type,
        String externalId,
        String title,
        String description,
        String author,
        String url,
        EventState state,
        Instant occurredAt,
        Instant sourceUpdatedAt
) {
    /** @throws IllegalArgumentException se o evento não passar nas regras de {@link ProjectEvent#create} */
    public ProjectEvent toProjectEvent(UUID repositoryId) {
        return ProjectEvent.create(repositoryId, type, externalId, title, description, author, url, state,
                occurredAt, sourceUpdatedAt);
    }
}
