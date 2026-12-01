package com.sentinel.core.adapter.out.persistence.repository;

import com.sentinel.core.adapter.out.persistence.entity.ProjectEventJpaEntity;
import com.sentinel.core.adapter.out.persistence.entity.ProjectJpaEntity;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import io.quarkus.hibernate.orm.panache.PanacheQuery;
import io.quarkus.panache.common.Page;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PanacheProjectEventRepository implements ProjectEventRepository {

    private final ProjectEventPanacheRepository eventRepo;
    private final ProjectPanacheRepository projectRepo;

    @Inject
    public PanacheProjectEventRepository(ProjectEventPanacheRepository eventRepo, ProjectPanacheRepository projectRepo) {
        this.eventRepo = eventRepo;
        this.projectRepo = projectRepo;
    }

    @Override
    @Transactional
    public boolean upsert(ProjectEvent event) {
        ProjectEventJpaEntity existing = eventRepo.find(
                        "project.id = ?1 and type = ?2 and externalId = ?3",
                        event.getProjectId(), event.getType().name(), event.getExternalId())
                .firstResult();
        if (existing != null) {
            existing.apply(event);
            return false;
        }
        ProjectJpaEntity project = projectRepo.findByIdOptional(event.getProjectId())
                .orElseThrow(() -> new IllegalArgumentException("Projeto não encontrado com id: " + event.getProjectId()));
        eventRepo.persist(ProjectEventJpaEntity.fromDomain(event, project));
        return true;
    }

    @Override
    public Optional<ProjectEvent> findByIdAndProjectId(UUID id, UUID projectId) {
        return eventRepo.find("id = ?1 and project.id = ?2", id, projectId)
                .firstResultOptional()
                .map(ProjectEventJpaEntity::toDomain);
    }

    @Override
    public PageResult<ProjectEvent> search(UUID projectId, EventType typeFilter, String textFilter, int page, int size) {
        StringBuilder where = new StringBuilder("project.id = ?1");
        List<Object> params = new ArrayList<>();
        params.add(projectId);
        if (typeFilter != null) {
            params.add(typeFilter.name());
            where.append(" and type = ?").append(params.size());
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

    @Override
    public Optional<Instant> findLastSourceUpdatedAt(UUID projectId) {
        Instant max = eventRepo.getEntityManager()
                .createQuery("select max(e.sourceUpdatedAt) from ProjectEventJpaEntity e where e.project.id = :projectId", Instant.class)
                .setParameter("projectId", projectId)
                .getSingleResult();
        return Optional.ofNullable(max);
    }
}
