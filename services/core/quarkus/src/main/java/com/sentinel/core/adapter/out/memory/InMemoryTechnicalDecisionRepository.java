package com.sentinel.core.adapter.out.memory;

import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.decision.DecisionStatus;
import com.sentinel.core.domain.decision.TechnicalDecision;
import com.sentinel.core.domain.decision.TechnicalDecisionRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class InMemoryTechnicalDecisionRepository implements TechnicalDecisionRepository {
    private final Map<UUID, TechnicalDecision> store = new ConcurrentHashMap<>();

    @Override
    public TechnicalDecision save(TechnicalDecision decision) {
        store.put(decision.getId(), decision);
        return decision;
    }

    @Override
    public Optional<TechnicalDecision> findById(UUID id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public Optional<TechnicalDecision> findByIdAndProjectId(UUID id, UUID projectId) {
        return Optional.ofNullable(store.get(id))
                .filter(d -> d.getProjectId().equals(projectId));
    }

    @Override
    public PageResult<TechnicalDecision> findByProjectIdPaged(
            UUID projectId,
            DecisionStatus statusFilter,
            String titleFilter,
            int page,
            int size
    ) {
        List<TechnicalDecision> filtered = store.values().stream()
                .filter(d -> d.getProjectId().equals(projectId))
                .filter(d -> statusFilter == null || d.getStatus() == statusFilter)
                .filter(d -> titleFilter == null || titleFilter.isBlank() || d.getTitle().toLowerCase().contains(titleFilter.trim().toLowerCase()))
                .sorted((a, b) -> {
                    int dateComp = b.getDecisionDate().compareTo(a.getDecisionDate());
                    if (dateComp != 0) return dateComp;
                    return b.getCreatedAt().compareTo(a.getCreatedAt());
                })
                .toList();

        long total = filtered.size();
        int fromIndex = Math.min(page * size, filtered.size());
        int toIndex = Math.min(fromIndex + size, filtered.size());
        List<TechnicalDecision> pageItems = filtered.subList(fromIndex, toIndex);

        return PageResult.of(pageItems, page, size, total);
    }

    @Override
    public TechnicalDecision saveWithLinks(TechnicalDecision decision, Collection<UUID> eventIds) {
        return save(decision);
    }

    @Override
    public Optional<TechnicalDecision> updateContent(UUID decisionId, UUID projectId, String title, String context,
                                                     String description) {
        return findByIdAndProjectId(decisionId, projectId).map(d -> {
            d.update(title, context, description);
            return d;
        });
    }

    @Override
    public Map<UUID, Long> countByProjectIds(Collection<UUID> projectIds) {
        return store.values().stream()
                .filter(d -> projectIds.contains(d.getProjectId()))
                .collect(Collectors.groupingBy(TechnicalDecision::getProjectId, Collectors.counting()));
    }

    public void clear() {
        store.clear();
    }
}
