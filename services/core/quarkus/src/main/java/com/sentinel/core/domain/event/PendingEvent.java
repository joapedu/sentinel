package com.sentinel.core.domain.event;

import java.time.Instant;
import java.util.UUID;

/** PR mesclado sem nenhuma decisão ligada (C5). */
public record PendingEvent(
        UUID eventId,
        String repository,
        String number,
        String title,
        String author,
        Instant occurredAt,
        String url
) {
}
