package com.sentinel.core.adapter.out.persistence.repository;

import com.sentinel.core.adapter.out.persistence.entity.ProjectJpaEntity;
import com.sentinel.core.adapter.out.persistence.entity.TechnicalDecisionJpaEntity;
import com.sentinel.core.adapter.out.persistence.support.PersistenceErrors;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.common.exception.DuplicateResourceException;
import com.sentinel.core.domain.decision.DecisionStatus;
import com.sentinel.core.domain.decision.TechnicalDecision;
import com.sentinel.core.domain.decision.TechnicalDecisionRepository;
import io.quarkus.hibernate.orm.panache.PanacheQuery;
import io.quarkus.panache.common.Page;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Adaptador da tabela {@code technical_decisions} (E5). */
@ApplicationScoped
public class PanacheTechnicalDecisionRepository implements TechnicalDecisionRepository {

    private final TechnicalDecisionPanacheRepository decisionPanacheRepo;
    private final ProjectPanacheRepository projectPanacheRepo;
    private final DecisionEventLinkPanacheRepository linkPanacheRepo;

    @Inject
    public PanacheTechnicalDecisionRepository(
            TechnicalDecisionPanacheRepository decisionPanacheRepo,
            ProjectPanacheRepository projectPanacheRepo,
            DecisionEventLinkPanacheRepository linkPanacheRepo
    ) {
        this.decisionPanacheRepo = decisionPanacheRepo;
        this.projectPanacheRepo = projectPanacheRepo;
        this.linkPanacheRepo = linkPanacheRepo;
    }

    @Override
    @Transactional
    public TechnicalDecision save(TechnicalDecision decision) {
        TechnicalDecisionJpaEntity entity = upsertEntity(decision);
        flush();
        return entity.toDomain();
    }

    /**
     * A7 — decisão, vínculos e (por trigger) histórico entram na mesma transação: se um vínculo
     * for recusado pelo banco, nada fica gravado.
     */
    @Override
    @Transactional
    public TechnicalDecision saveWithLinks(TechnicalDecision decision, Collection<UUID> eventIds) {
        TechnicalDecisionJpaEntity entity = upsertEntity(decision);
        flush();
        for (UUID eventId : eventIds) {
            if (!PanacheDecisionEventLinkRepository.insertLink(linkPanacheRepo, decision.getId(), eventId)) {
                throw new DuplicateResourceException("Evento " + eventId + " informado mais de uma vez");
            }
        }
        return entity.toDomain();
    }

    /** A9 — a linha da decisão fica travada (SELECT ... FOR UPDATE) até o fim da transação. */
    @Override
    @Transactional
    public Optional<TechnicalDecision> updateContent(UUID decisionId, UUID projectId, String title, String context,
                                                     String description) {
        TechnicalDecisionJpaEntity entity = decisionPanacheRepo.getEntityManager()
                .find(TechnicalDecisionJpaEntity.class, decisionId, LockModeType.PESSIMISTIC_WRITE);
        if (entity == null || !entity.project.id.equals(projectId)) {
            return Optional.empty();
        }
        TechnicalDecision domain = entity.toDomain();
        domain.update(title, context, description);
        entity.apply(domain);
        flush();
        return Optional.of(entity.toDomain());
    }

    private TechnicalDecisionJpaEntity upsertEntity(TechnicalDecision decision) {
        ProjectJpaEntity project = projectPanacheRepo.findByIdOptional(decision.getProjectId())
                .orElseThrow(() -> new IllegalArgumentException("Projeto não encontrado com id: " + decision.getProjectId()));

        TechnicalDecisionJpaEntity entity = decisionPanacheRepo.findByIdOptional(decision.getId()).orElse(null);
        if (entity == null) {
            entity = TechnicalDecisionJpaEntity.fromDomain(decision, project);
            decisionPanacheRepo.persist(entity);
        } else {
            entity.apply(decision);
        }
        return entity;
    }

    private void flush() {
        try {
            decisionPanacheRepo.flush();
        } catch (PersistenceException e) {
            throw PersistenceErrors.translate(e, "Decisão duplicada");
        }
    }

    @Override
    public Optional<TechnicalDecision> findById(UUID id) {
        return decisionPanacheRepo.findByIdOptional(id).map(TechnicalDecisionJpaEntity::toDomain);
    }

    @Override
    public Optional<TechnicalDecision> findByIdAndProjectId(UUID id, UUID projectId) {
        return decisionPanacheRepo.find("id = ?1 and project.id = ?2", id, projectId)
                .firstResultOptional()
                .map(TechnicalDecisionJpaEntity::toDomain);
    }

    @Override
    public PageResult<TechnicalDecision> findByProjectIdPaged(
            UUID projectId,
            DecisionStatus statusFilter,
            String titleFilter,
            int page,
            int size
    ) {
        StringBuilder query = new StringBuilder("project.id = :projectId");
        Map<String, Object> params = new HashMap<>();
        params.put("projectId", projectId);

        if (statusFilter != null) {
            query.append(" and status = :status");
            params.put("status", statusFilter.name());
        }

        if (titleFilter != null && !titleFilter.isBlank()) {
            query.append(" and lower(title) like :title");
            params.put("title", "%" + titleFilter.trim().toLowerCase() + "%");
        }

        query.append(" order by decisionDate desc, createdAt desc");

        PanacheQuery<TechnicalDecisionJpaEntity> panacheQuery = decisionPanacheRepo.find(query.toString(), params);
        long total = panacheQuery.count();
        List<TechnicalDecision> items = panacheQuery.page(Page.of(page, size))
                .list()
                .stream()
                .map(TechnicalDecisionJpaEntity::toDomain)
                .toList();

        return PageResult.of(items, page, size, total);
    }

    @Override
    public Map<UUID, Long> countByProjectIds(Collection<UUID> projectIds) {
        Map<UUID, Long> counts = new HashMap<>();
        if (projectIds.isEmpty()) {
            return counts;
        }
        List<Object[]> rows = decisionPanacheRepo.getEntityManager()
                .createQuery("select d.project.id, count(d) from TechnicalDecisionJpaEntity d"
                        + " where d.project.id in :ids group by d.project.id", Object[].class)
                .setParameter("ids", projectIds)
                .getResultList();
        for (Object[] row : rows) {
            counts.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }
}
