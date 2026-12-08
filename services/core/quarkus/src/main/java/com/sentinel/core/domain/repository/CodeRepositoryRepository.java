package com.sentinel.core.domain.repository;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Porta de persistência dos repositórios (E3). */
public interface CodeRepositoryRepository {

    /** Insere o repositório. Lança DuplicateResourceException se já estiver no projeto. */
    CodeRepository save(CodeRepository repository);

    Optional<CodeRepository> findByIdAndProjectId(UUID id, UUID projectId);

    List<CodeRepository> findByProjectId(UUID projectId);

    List<CodeRepository> findByProjectIds(Collection<UUID> projectIds);

    List<CodeRepository> findAll();

    boolean existsById(UUID id);

    boolean existsInProject(UUID projectId, String owner, String name);

    /**
     * Tenta iniciar a sincronização: só uma por repositório de cada vez, e não antes de
     * {@code minInterval} desde a última. Vazio se a trava não foi obtida.
     */
    Optional<SyncLease> tryStartSync(UUID repositoryId, Duration minInterval);

    /** Fecha a sincronização com sucesso: atualiza a data, libera a trava e grava o histórico. */
    void finishSync(UUID repositoryId, Instant syncedAt, SyncSummary summary);

    /** Fecha a sincronização com falha: libera a trava e grava FALHA_SINCRONIZACAO. */
    void failSync(UUID repositoryId, String reason);
}
