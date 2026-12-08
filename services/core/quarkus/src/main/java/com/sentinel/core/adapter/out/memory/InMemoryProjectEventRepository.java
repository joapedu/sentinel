package com.sentinel.core.adapter.out.memory;

import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** Repositório de eventos em memória, para testes unitários dos casos de uso. */
public class InMemoryProjectEventRepository implements ProjectEventRepository {

    private record Key(UUID repositoryId, EventType type, String externalId) {
    }

    private final Map<Key, ProjectEvent> store = new ConcurrentHashMap<>();
    private final Function<UUID, UUID> projectOfRepository;

    /** @param projectOfRepository resolve o projeto de um repositório (as consultas por projeto precisam). */
    public InMemoryProjectEventRepository(Function<UUID, UUID> projectOfRepository) {
        this.projectOfRepository = projectOfRepository;
    }

    @Override
    public boolean upsert(ProjectEvent event) {
        Key key = new Key(event.getRepositoryId(), event.getType(), event.getExternalId());
        ProjectEvent existing = store.get(key);
        if (existing == null) {
            store.put(key, event);
            return true;
        }
        store.put(key, new ProjectEvent(
                existing.getId(), event.getRepositoryId(), event.getType(), event.getExternalId(), event.getTitle(),
                event.getDescription(), event.getAuthor(), event.getUrl(), event.getState(), event.getOccurredAt(),
                event.getSourceUpdatedAt(), existing.getCreatedAt()));
        return false;
    }

    @Override
    public Optional<ProjectEvent> findByIdAndProjectId(UUID id, UUID projectId) {
        return store.values().stream()
                .filter(e -> e.getId().equals(id) && inProject(e, projectId))
                .findFirst();
    }

    @Override
    public List<ProjectEvent> findByIdsInProject(Collection<UUID> ids, UUID projectId) {
        return store.values().stream()
                .filter(e -> ids.contains(e.getId()) && inProject(e, projectId))
                .toList();
    }

    @Override
    public PageResult<ProjectEvent> search(UUID projectId, UUID repositoryId, EventType typeFilter,
                                           EventState stateFilter, String textFilter, int page, int size) {
        String text = textFilter == null ? null : textFilter.trim().toLowerCase(Locale.ROOT);
        List<ProjectEvent> filtered = store.values().stream()
                .filter(e -> inProject(e, projectId))
                .filter(e -> repositoryId == null || e.getRepositoryId().equals(repositoryId))
                .filter(e -> typeFilter == null || e.getType() == typeFilter)
                .filter(e -> stateFilter == null || e.getState() == stateFilter)
                .filter(e -> text == null || text.isEmpty() || matches(e, text))
                .sorted(Comparator.comparing(ProjectEvent::getOccurredAt).reversed())
                .toList();
        int from = Math.min(page * size, filtered.size());
        int to = Math.min(from + size, filtered.size());
        return PageResult.of(filtered.subList(from, to), page, size, filtered.size());
    }

    public int size() {
        return store.size();
    }

    private boolean inProject(ProjectEvent e, UUID projectId) {
        return projectId.equals(projectOfRepository.apply(e.getRepositoryId()));
    }

    private static boolean matches(ProjectEvent e, String text) {
        return contains(e.getTitle(), text) || contains(e.getExternalId(), text) || contains(e.getAuthor(), text);
    }

    private static boolean contains(String value, String text) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(text);
    }
}
