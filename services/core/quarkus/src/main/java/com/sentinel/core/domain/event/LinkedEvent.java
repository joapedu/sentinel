package com.sentinel.core.domain.event;

import java.time.Instant;

/** Evento ligado a uma decisão, com o repositório de origem e a data do vínculo (C2). */
public record LinkedEvent(ProjectEvent event, String repository, Instant linkedAt) {
}
