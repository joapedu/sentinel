package com.sentinel.core.adapter.out.persistence.entity;

import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Tabela {@code project_events} (E4). A gravação é feita por SQL nativo (upsert com ON CONFLICT);
 * a entidade é usada para leitura.
 */
@Entity
@Table(name = "project_events")
public class ProjectEventJpaEntity {
    @Id
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false)
    public RepositoryJpaEntity repository;

    @Column(nullable = false, length = 30)
    public String type;

    @Column(name = "external_id", nullable = false, length = 100)
    public String externalId;

    @Column(nullable = false, length = 500)
    public String title;

    @Column(columnDefinition = "TEXT")
    public String description;

    @Column(length = 120)
    public String author;

    @Column(length = 500)
    public String url;

    @Column(length = 30)
    public String state;

    @Column(name = "occurred_at", nullable = false)
    public Instant occurredAt;

    @Column(name = "source_updated_at", nullable = false)
    public Instant sourceUpdatedAt;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;

    public ProjectEventJpaEntity() {
    }

    public ProjectEvent toDomain() {
        return new ProjectEvent(
                id,
                repository.id,
                EventType.valueOf(type),
                externalId,
                title,
                description,
                author,
                url,
                state == null ? null : EventState.valueOf(state),
                occurredAt,
                sourceUpdatedAt,
                createdAt
        );
    }
}
