package com.sentinel.core.domain.event;

import java.util.List;
import java.util.UUID;

/** Porta do relacionamento decisão ↔ evento (E6). */
public interface DecisionEventLinkRepository {
    /**
     * Cria o vínculo.
     *
     * @return false se o vínculo já existia
     * @throws com.sentinel.core.domain.common.exception.BusinessRuleViolationException se o evento
     *         não for do mesmo projeto da decisão (regra garantida pelo banco)
     */
    boolean link(UUID decisionId, UUID eventId);

    /** Eventos ligados à decisão, com o repositório e a data do vínculo, por data do evento. */
    List<LinkedEvent> findLinkedEvents(UUID decisionId);
}
