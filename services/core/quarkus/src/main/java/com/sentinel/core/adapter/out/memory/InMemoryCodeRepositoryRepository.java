package com.sentinel.core.adapter.out.memory;

import com.sentinel.core.domain.common.exception.DuplicateResourceException;
import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.domain.repository.CodeRepositoryRepository;
import com.sentinel.core.domain.repository.SyncLease;
import com.sentinel.core.domain.repository.SyncSummary;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Repositórios em memória, para testes unitários. Registra também os fechamentos de sincronização. */
public class InMemoryCodeRepositoryRepository implements CodeRepositoryRepository {

    /** Fechamento de sincronização registrado (sucesso ou falha). */
    public record SyncRecord(UUID repositoryId, boolean success, SyncSummary summary, String reason) {
    }

    private final Map<UUID, CodeRepository> store = new ConcurrentHashMap<>();
    private final Set<UUID> syncing = ConcurrentHashMap.newKeySet();
    private final List<SyncRecord> syncRecords = new ArrayList<>();

    @Override
    public CodeRepository save(CodeRepository repository) {
        if (existsInProject(repository.getProjectId(), repository.getOwner(), repository.getName())) {
            throw new DuplicateResourceException("Repositório já vinculado: " + repository.fullName());
        }
        store.put(repository.getId(), repository);
        return repository;
    }

    @Override
    public Optional<CodeRepository> findByIdAndProjectId(UUID id, UUID projectId) {
        return Optional.ofNullable(store.get(id)).filter(r -> r.getProjectId().equals(projectId));
    }

    @Override
    public List<CodeRepository> findByProjectId(UUID projectId) {
        return store.values().stream()
                .filter(r -> r.getProjectId().equals(projectId))
                .sorted(Comparator.comparing(CodeRepository::getCreatedAt))
                .toList();
    }

    @Override
    public List<CodeRepository> findByProjectIds(Collection<UUID> projectIds) {
        return store.values().stream().filter(r -> projectIds.contains(r.getProjectId())).toList();
    }

    @Override
    public List<CodeRepository> findAll() {
        return List.copyOf(store.values());
    }

    @Override
    public boolean existsById(UUID id) {
        return store.containsKey(id);
    }

    @Override
    public boolean existsInProject(UUID projectId, String owner, String name) {
        return store.values().stream().anyMatch(r -> r.getProjectId().equals(projectId)
                && r.getOwner().equalsIgnoreCase(owner) && r.getName().equalsIgnoreCase(name));
    }

    @Override
    public Optional<SyncLease> tryStartSync(UUID repositoryId, Duration minInterval) {
        CodeRepository repository = store.get(repositoryId);
        if (repository == null || !syncing.add(repositoryId)) {
            return Optional.empty();
        }
        Instant last = repository.getLastSyncedAt();
        if (last != null && last.isAfter(Instant.now().minus(minInterval))) {
            syncing.remove(repositoryId);
            return Optional.empty();
        }
        return Optional.of(new SyncLease(last));
    }

    @Override
    public void finishSync(UUID repositoryId, Instant syncedAt, SyncSummary summary) {
        syncing.remove(repositoryId);
        CodeRepository r = store.get(repositoryId);
        store.put(repositoryId, new CodeRepository(r.getId(), r.getProjectId(), r.getOwner(), r.getName(), r.getUrl(),
                syncedAt, r.getCreatedAt()));
        syncRecords.add(new SyncRecord(repositoryId, true, summary, null));
    }

    @Override
    public void failSync(UUID repositoryId, String reason) {
        syncing.remove(repositoryId);
        syncRecords.add(new SyncRecord(repositoryId, false, null, reason));
    }

    public List<SyncRecord> syncRecords() {
        return List.copyOf(syncRecords);
    }

    /** Resolve o projeto de um repositório (para o repositório de eventos em memória). */
    public UUID projectOf(UUID repositoryId) {
        CodeRepository r = store.get(repositoryId);
        return r == null ? null : r.getProjectId();
    }
}
