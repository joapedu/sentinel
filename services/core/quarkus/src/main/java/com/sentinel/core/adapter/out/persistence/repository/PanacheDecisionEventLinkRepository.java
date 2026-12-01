package com.sentinel.core.adapter.out.persistence.repository;

import com.sentinel.core.adapter.out.persistence.entity.DecisionEventLinkJpaEntity;
import com.sentinel.core.adapter.out.persistence.entity.ProjectEventJpaEntity;
import com.sentinel.core.adapter.out.persistence.entity.TechnicalDecisionJpaEntity;
import com.sentinel.core.domain.event.DecisionEventLinkRepository;
import com.sentinel.core.domain.event.ProjectEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class PanacheDecisionEventLinkRepository implements DecisionEventLinkRepository {

    private final DecisionEventLinkPanacheRepository linkRepo;
    private final ProjectEventPanacheRepository eventRepo;
    private final TechnicalDecisionPanacheRepository decisionRepo;

    @Inject
    public PanacheDecisionEventLinkRepository(
            DecisionEventLinkPanacheRepository linkRepo,
            ProjectEventPanacheRepository eventRepo,
            TechnicalDecisionPanacheRepository decisionRepo
    ) {
        this.linkRepo = linkRepo;
        this.eventRepo = eventRepo;
        this.decisionRepo = decisionRepo;
    }

    @Override
    @Transactional
    public boolean link(UUID decisionId, UUID eventId) {
        if (linkRepo.count("decision.id = ?1 and event.id = ?2", decisionId, eventId) > 0) {
            return false;
        }
        TechnicalDecisionJpaEntity decision = decisionRepo.findByIdOptional(decisionId)
                .orElseThrow(() -> new IllegalArgumentException("Decisão não encontrada com id: " + decisionId));
        ProjectEventJpaEntity event = eventRepo.findByIdOptional(eventId)
                .orElseThrow(() -> new IllegalArgumentException("Evento não encontrado com id: " + eventId));
        DecisionEventLinkJpaEntity link = new DecisionEventLinkJpaEntity();
        link.id = UUID.randomUUID();
        link.decision = decision;
        link.event = event;
        link.createdAt = Instant.now();
        linkRepo.persist(link);
        return true;
    }

    @Override
    @Transactional
    public List<ProjectEvent> findEventsByDecisionId(UUID decisionId) {
        return linkRepo.find("decision.id = ?1 order by event.occurredAt desc", decisionId)
                .list().stream()
                .map(l -> l.event.toDomain())
                .toList();
    }
}
