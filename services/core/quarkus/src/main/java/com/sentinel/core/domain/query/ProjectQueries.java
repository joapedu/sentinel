package com.sentinel.core.domain.query;

import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.decision.DecisionSearchResult;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.PendingEvent;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Consultas de leitura que respondem à dor do produto (C1 e C5), implementadas no banco. */
public interface ProjectQueries {

    /** C1 — decisões do projeto que contêm o termo, da mais relevante para a menos. */
    PageResult<DecisionSearchResult> searchDecisions(UUID projectId, String term, LocalDate from, LocalDate to,
                                                     EventType eventType, int page, int size);

    /** C5 — PRs mesclados nos últimos {@code days} dias que não têm decisão ligada. */
    List<PendingEvent> pendingEvents(UUID projectId, int days);
}
