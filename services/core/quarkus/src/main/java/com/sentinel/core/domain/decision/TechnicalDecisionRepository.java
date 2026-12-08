package com.sentinel.core.domain.decision;

import com.sentinel.core.domain.common.PageResult;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface TechnicalDecisionRepository {
    TechnicalDecision save(TechnicalDecision decision);

    /**
     * A7 — grava a decisão e os vínculos com os eventos numa única transação.
     * Se um vínculo for recusado, nada é gravado.
     */
    TechnicalDecision saveWithLinks(TechnicalDecision decision, Collection<UUID> eventIds);

    /**
     * A9 — trava a linha da decisão (SELECT ... FOR UPDATE), aplica a alteração e grava.
     *
     * @return a decisão alterada, ou vazio se não existir no projeto
     */
    Optional<TechnicalDecision> updateContent(UUID decisionId, UUID projectId, String title, String context,
                                              String description);

    Optional<TechnicalDecision> findById(UUID id);

    Optional<TechnicalDecision> findByIdAndProjectId(UUID id, UUID projectId);

    PageResult<TechnicalDecision> findByProjectIdPaged(UUID projectId, DecisionStatus statusFilter, String titleFilter,
                                                       int page, int size);

    /** C6 — quantidade de decisões por projeto. */
    Map<UUID, Long> countByProjectIds(Collection<UUID> projectIds);
}
