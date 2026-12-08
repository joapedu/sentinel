package com.sentinel.core.adapter.out.persistence.repository;

import com.sentinel.core.adapter.out.persistence.entity.DecisionEventLinkJpaEntity;
import com.sentinel.core.adapter.out.persistence.support.PersistenceErrors;
import com.sentinel.core.domain.event.DecisionEventLinkRepository;
import com.sentinel.core.domain.event.LinkedEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.UUID;

/** Adaptador da tabela associativa {@code decision_event_links} (E6). */
@ApplicationScoped
public class PanacheDecisionEventLinkRepository implements DecisionEventLinkRepository {

    /**
     * A PK composta (decision_id, event_id) impede o vínculo repetido mesmo com dois cliques
     * simultâneos; ON CONFLICT DO NOTHING devolve 0 linhas nesse caso. O trigger
     * trg_vinculo_mesmo_projeto recusa evento de outro projeto (SQLSTATE SN001).
     */
    static final String INSERT_LINK_SQL = """
            INSERT INTO decision_event_links (decision_id, event_id, created_at)
            VALUES (?1, ?2, now())
            ON CONFLICT (decision_id, event_id) DO NOTHING
            """;

    private final DecisionEventLinkPanacheRepository linkRepo;

    @Inject
    public PanacheDecisionEventLinkRepository(DecisionEventLinkPanacheRepository linkRepo) {
        this.linkRepo = linkRepo;
    }

    @Override
    @Transactional
    public boolean link(UUID decisionId, UUID eventId) {
        return insertLink(linkRepo, decisionId, eventId);
    }

    /** Usado também por {@link PanacheTechnicalDecisionRepository#saveWithLinks}, na mesma transação. */
    static boolean insertLink(DecisionEventLinkPanacheRepository repo, UUID decisionId, UUID eventId) {
        try {
            int inserted = repo.getEntityManager().createNativeQuery(INSERT_LINK_SQL)
                    .setParameter(1, decisionId)
                    .setParameter(2, eventId)
                    .executeUpdate();
            return inserted > 0;
        } catch (PersistenceException e) {
            throw PersistenceErrors.translate(e, "Evento já vinculado à decisão");
        }
    }

    @Override
    @Transactional
    public List<LinkedEvent> findLinkedEvents(UUID decisionId) {
        return linkRepo.getEntityManager()
                .createQuery("""
                        select l from DecisionEventLinkJpaEntity l
                          join fetch l.event e
                          join fetch e.repository
                         where l.id.decisionId = :decisionId
                         order by e.occurredAt, e.id
                        """, DecisionEventLinkJpaEntity.class)
                .setParameter("decisionId", decisionId)
                .getResultList().stream()
                .map(l -> new LinkedEvent(l.event.toDomain(), l.event.repository.fullName(), l.createdAt))
                .toList();
    }
}
