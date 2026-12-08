package com.sentinel.core.domain.decision;

import java.time.LocalDate;
import java.util.UUID;

/** Resultado da busca por palavra-chave (C1). {@code snippet} traz os termos entre &lt;mark&gt;. */
public record DecisionSearchResult(
        UUID id,
        String title,
        String snippet,
        LocalDate decisionDate,
        long linkedEvents,
        double relevance
) {
}
