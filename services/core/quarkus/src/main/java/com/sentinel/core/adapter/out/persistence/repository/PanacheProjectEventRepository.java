package com.sentinel.core.adapter.out.persistence.repository;

import com.sentinel.core.adapter.out.persistence.entity.ProjectEventJpaEntity;
import com.sentinel.core.adapter.out.persistence.support.SqlValues;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import io.quarkus.hibernate.orm.panache.PanacheQuery;
import io.quarkus.panache.common.Page;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador da tabela {@code project_events} (E4). */
@ApplicationScoped
public class PanacheProjectEventRepository implements ProjectEventRepository {

    /**
     * Upsert idempotente (Entrega 2, "Registro duplicado"): o trio (repositório, tipo, id externo)
     * é UNIQUE; se o evento já existe, é atualizado. {@code xmax = 0} só é verdadeiro na linha
     * recém-inserida, então uma única ida ao banco diz se houve inserção ou atualização.
     */
    static final String UPSERT_SQL = """
            INSERT INTO project_events (id, repository_id, type, external_id, title, description, author, url,
                                        state, occurred_at, source_updated_at, created_at)
            VALUES (?1, ?2, ?3, ?4, ?5,
                    NULLIF(CAST(?6 AS text), ''), NULLIF(CAST(?7 AS text), ''), NULLIF(CAST(?8 AS text), ''),
                    NULLIF(CAST(?9 AS text), ''), ?10, ?11, ?12)
            ON CONFLICT (repository_id, type, external_id) DO UPDATE
               SET title             = EXCLUDED.title,
                   description       = EXCLUDED.description,
                   author            = EXCLUDED.author,
                   url               = EXCLUDED.url,
                   state             = EXCLUDED.state,
                   occurred_at       = EXCLUDED.occurred_at,
                   source_updated_at = EXCLUDED.source_updated_at
            RETURNING (xmax = 0) AS inserted
            """;

    private final ProjectEventPanacheRepository eventRepo;

    @Inject
    public PanacheProjectEventRepository(ProjectEventPanacheRepository eventRepo) {
        this.eventRepo = eventRepo;
    }

    @Override
    @Transactional
    public boolean upsert(ProjectEvent event) {
        Object inserted = eventRepo.getEntityManager().createNativeQuery(UPSERT_SQL)
                .setParameter(1, event.getId())
                .setParameter(2, event.getRepositoryId())
                .setParameter(3, event.getType().name())
                .setParameter(4, event.getExternalId())
                .setParameter(5, event.getTitle())
                .setParameter(6, SqlValues.optional(event.getDescription()))
                .setParameter(7, SqlValues.optional(event.getAuthor()))
                .setParameter(8, SqlValues.optional(event.getUrl()))
                .setParameter(9, SqlValues.optional(event.getState()))
                .setParameter(10, event.getOccurredAt())
                .setParameter(11, event.getSourceUpdatedAt())
                .setParameter(12, event.getCreatedAt())
                .getSingleResult();
        return Boolean.TRUE.equals(inserted);
    }

    @Override
    public Optional<ProjectEvent> findByIdAndProjectId(UUID id, UUID projectId) {
        return eventRepo.find("id = ?1 and repository.projectId = ?2", id, projectId)
                .firstResultOptional()
                .map(ProjectEventJpaEntity::toDomain);
    }

    @Override
    public List<ProjectEvent> findByIdsInProject(Collection<UUID> ids, UUID projectId) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return eventRepo.list("id in ?1 and repository.projectId = ?2", ids, projectId).stream()
                .map(ProjectEventJpaEntity::toDomain)
                .toList();
    }

    @Override
    public PageResult<ProjectEvent> search(UUID projectId, UUID repositoryId, EventType typeFilter,
                                           EventState stateFilter, String textFilter, int page, int size) {
        StringBuilder where = new StringBuilder("repository.projectId = ?1");
        List<Object> params = new ArrayList<>();
        params.add(projectId);
        if (repositoryId != null) {
            params.add(repositoryId);
            where.append(" and repository.id = ?").append(params.size());
        }
        if (typeFilter != null) {
            params.add(typeFilter.name());
            where.append(" and type = ?").append(params.size());
        }
        if (stateFilter != null) {
            params.add(stateFilter.name());
            where.append(" and state = ?").append(params.size());
        }
        if (textFilter != null && !textFilter.isBlank()) {
            params.add("%" + textFilter.trim().toLowerCase() + "%");
            where.append(" and (lower(title) like ?").append(params.size())
                    .append(" or lower(externalId) like ?").append(params.size())
                    .append(" or lower(author) like ?").append(params.size()).append(")");
        }
        PanacheQuery<ProjectEventJpaEntity> query =
                eventRepo.find(where + " order by occurredAt desc, id", params.toArray());
        long total = query.count();
        List<ProjectEvent> items = query.page(Page.of(page, size)).list().stream()
                .map(ProjectEventJpaEntity::toDomain)
                .toList();
        return PageResult.of(items, page, size, total);
    }
}
