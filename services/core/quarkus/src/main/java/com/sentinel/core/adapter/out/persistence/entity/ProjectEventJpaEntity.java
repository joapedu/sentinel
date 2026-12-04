package com.sentinel.core.adapter.out.persistence.entity;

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

@Entity
@Table(name = "project_events")
public class ProjectEventJpaEntity {
    @Id
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    public ProjectJpaEntity project;

    @Column(nullable = false, length = 30)
    public String type;

    @Column(name = "external_id", nullable = false, length = 100)
    public String externalId;

    @Column(nullable = false, length = 500)
    public String title;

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
                project.id,
                EventType.valueOf(type),
                externalId,
                title,
                author,
                url,
                state,
                occurredAt,
                sourceUpdatedAt,
                createdAt
        );
    }

    public static ProjectEventJpaEntity fromDomain(ProjectEvent domain, ProjectJpaEntity project) {
        ProjectEventJpaEntity entity = new ProjectEventJpaEntity();
        entity.id = domain.getId();
        entity.project = project;
        entity.type = domain.getType().name();
        entity.externalId = domain.getExternalId();
        entity.createdAt = domain.getCreatedAt();
        entity.apply(domain);
        return entity;
    }

    public void apply(ProjectEvent domain) {
        this.title = domain.getTitle();
        this.author = domain.getAuthor();
        this.url = domain.getUrl();
        this.state = domain.getState();
        this.occurredAt = domain.getOccurredAt();
        this.sourceUpdatedAt = domain.getSourceUpdatedAt();
    }
}
