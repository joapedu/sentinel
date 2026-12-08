package com.sentinel.core.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Tabela associativa {@code decision_event_links} (E6). Vínculos são criados por SQL nativo
 * ({@code INSERT ... ON CONFLICT DO NOTHING}); a entidade serve para leitura.
 */
@Entity
@Table(name = "decision_event_links")
public class DecisionEventLinkJpaEntity {
    @EmbeddedId
    public DecisionEventLinkId id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false, insertable = false, updatable = false)
    public ProjectEventJpaEntity event;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;

    public DecisionEventLinkJpaEntity() {
    }
}
