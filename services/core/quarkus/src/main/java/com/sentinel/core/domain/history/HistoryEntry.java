package com.sentinel.core.domain.history;

import java.time.Instant;
import java.util.UUID;

/** Uma linha da linha do tempo do projeto. {@code details} é JSON (valores antigos, totais). */
public record HistoryEntry(
        UUID id,
        UUID projectId,
        HistoryAction action,
        String description,
        String details,
        Instant createdAt
) {
}
