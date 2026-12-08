package com.sentinel.core.adapter.out.persistence.repository;

import com.sentinel.core.adapter.out.persistence.entity.RepositoryJpaEntity;
import com.sentinel.core.adapter.out.persistence.support.PersistenceErrors;
import com.sentinel.core.adapter.out.persistence.support.SqlValues;
import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.domain.repository.CodeRepositoryRepository;
import com.sentinel.core.domain.repository.SyncLease;
import com.sentinel.core.domain.repository.SyncSummary;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Adaptador da tabela {@code repositories} (E3), incluindo a trava de sincronização (A6). */
@ApplicationScoped
public class PanacheCodeRepositoryRepository implements CodeRepositoryRepository {

    /** Uma sincronização "presa" (processo caiu no meio) é liberada depois deste tempo. */
    static final int STALE_LEASE_MINUTES = 15;

    private static final String START_SYNC_SQL = """
            UPDATE repositories
               SET sync_started_at = now()
             WHERE id = ?1
               AND (sync_started_at IS NULL OR sync_started_at < now() - CAST(?2 AS integer) * interval '1 minute')
               AND (last_synced_at IS NULL OR last_synced_at <= now() - CAST(?3 AS integer) * interval '1 second')
            """;

    private static final String HISTORY_SYNC_OK_SQL = """
            INSERT INTO project_history (project_id, action, description, details)
            VALUES (?1, 'REPOSITORIO_SINCRONIZADO', ?2,
                    jsonb_build_object('repositoryId', CAST(?3 AS uuid),
                                       'recebidos', CAST(?4 AS integer),
                                       'inseridos', CAST(?5 AS integer),
                                       'atualizados', CAST(?6 AS integer),
                                       'descartados', CAST(?7 AS integer)))
            """;

    private static final String HISTORY_SYNC_FAIL_SQL = """
            INSERT INTO project_history (project_id, action, description, details)
            VALUES (?1, 'FALHA_SINCRONIZACAO', ?2,
                    jsonb_build_object('repositoryId', CAST(?3 AS uuid), 'motivo', CAST(?4 AS text)))
            """;

    private final RepositoryPanacheRepository panacheRepo;

    @Inject
    public PanacheCodeRepositoryRepository(RepositoryPanacheRepository panacheRepo) {
        this.panacheRepo = panacheRepo;
    }

    private EntityManager em() {
        return panacheRepo.getEntityManager();
    }

    @Override
    @Transactional
    public CodeRepository save(CodeRepository repository) {
        RepositoryJpaEntity entity = RepositoryJpaEntity.fromDomain(repository);
        try {
            panacheRepo.persist(entity);
            panacheRepo.flush();
        } catch (PersistenceException e) {
            throw PersistenceErrors.translate(e,
                    "O repositório " + repository.fullName() + " já está vinculado a este projeto");
        }
        return entity.toDomain();
    }

    @Override
    public Optional<CodeRepository> findByIdAndProjectId(UUID id, UUID projectId) {
        return panacheRepo.find("id = ?1 and projectId = ?2", id, projectId)
                .firstResultOptional()
                .map(RepositoryJpaEntity::toDomain);
    }

    @Override
    public List<CodeRepository> findByProjectId(UUID projectId) {
        return panacheRepo.list("projectId = ?1 order by createdAt", projectId).stream()
                .map(RepositoryJpaEntity::toDomain)
                .toList();
    }

    @Override
    public List<CodeRepository> findByProjectIds(Collection<UUID> projectIds) {
        if (projectIds.isEmpty()) {
            return List.of();
        }
        return panacheRepo.list("projectId in ?1 order by createdAt", projectIds).stream()
                .map(RepositoryJpaEntity::toDomain)
                .toList();
    }

    @Override
    public List<CodeRepository> findAll() {
        return panacheRepo.listAll().stream().map(RepositoryJpaEntity::toDomain).toList();
    }

    @Override
    public boolean existsById(UUID id) {
        return panacheRepo.count("id", id) > 0;
    }

    @Override
    public boolean existsInProject(UUID projectId, String owner, String name) {
        return panacheRepo.count("projectId = ?1 and lower(owner) = ?2 and lower(name) = ?3",
                projectId, owner.toLowerCase(Locale.ROOT), name.toLowerCase(Locale.ROOT)) > 0;
    }

    /**
     * Trava por arrendamento: o UPDATE condicional é atômico no PostgreSQL, então só uma
     * requisição consegue marcar {@code sync_started_at}. A trava não fica presa durante a
     * chamada de rede ao coletor (diferente de um SELECT ... FOR UPDATE aberto).
     */
    @Override
    @Transactional
    public Optional<SyncLease> tryStartSync(UUID repositoryId, Duration minInterval) {
        int updated = em().createNativeQuery(START_SYNC_SQL)
                .setParameter(1, repositoryId)
                .setParameter(2, STALE_LEASE_MINUTES)
                .setParameter(3, (int) Math.max(0, minInterval.toSeconds()))
                .executeUpdate();
        if (updated == 0) {
            return Optional.empty();
        }
        Object lastSyncedAt = em().createNativeQuery("SELECT last_synced_at FROM repositories WHERE id = ?1")
                .setParameter(1, repositoryId)
                .getSingleResult();
        return Optional.of(new SyncLease(SqlValues.instant(lastSyncedAt)));
    }

    @Override
    @Transactional
    public void finishSync(UUID repositoryId, Instant syncedAt, SyncSummary summary) {
        RepositoryJpaEntity entity = em().find(RepositoryJpaEntity.class, repositoryId, LockModeType.PESSIMISTIC_WRITE);
        if (entity == null) {
            return;
        }
        entity.lastSyncedAt = syncedAt;
        entity.syncStartedAt = null;
        em().createNativeQuery(HISTORY_SYNC_OK_SQL)
                .setParameter(1, entity.projectId)
                .setParameter(2, String.format("Repositório %s sincronizado: %d novos, %d atualizados, %d descartados",
                        entity.fullName(), summary.inserted(), summary.updated(), summary.discarded()))
                .setParameter(3, repositoryId)
                .setParameter(4, summary.received())
                .setParameter(5, summary.inserted())
                .setParameter(6, summary.updated())
                .setParameter(7, summary.discarded())
                .executeUpdate();
    }

    @Override
    @Transactional
    public void failSync(UUID repositoryId, String reason) {
        RepositoryJpaEntity entity = em().find(RepositoryJpaEntity.class, repositoryId, LockModeType.PESSIMISTIC_WRITE);
        if (entity == null) {
            return;
        }
        entity.syncStartedAt = null;
        String motivo = reason == null || reason.isBlank() ? "erro desconhecido" : reason;
        em().createNativeQuery(HISTORY_SYNC_FAIL_SQL)
                .setParameter(1, entity.projectId)
                .setParameter(2, "Falha ao sincronizar " + entity.fullName() + ": " + motivo)
                .setParameter(3, repositoryId)
                .setParameter(4, motivo)
                .executeUpdate();
    }
}
