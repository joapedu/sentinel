package com.sentinel.core.adapter.out.persistence.repository;

import com.sentinel.core.adapter.out.persistence.entity.DecisionEventLinkId;
import com.sentinel.core.adapter.out.persistence.entity.DecisionEventLinkJpaEntity;
import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class DecisionEventLinkPanacheRepository
        implements PanacheRepositoryBase<DecisionEventLinkJpaEntity, DecisionEventLinkId> {
}
