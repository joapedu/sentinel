package com.sentinel.core.domain.event;

import java.util.List;
import java.util.UUID;

public interface DecisionEventLinkRepository {
    /** Cria o vínculo entre decisão e evento. Retorna false se já existia. */
    boolean link(UUID decisionId, UUID eventId);

    List<ProjectEvent> findEventsByDecisionId(UUID decisionId);
}
