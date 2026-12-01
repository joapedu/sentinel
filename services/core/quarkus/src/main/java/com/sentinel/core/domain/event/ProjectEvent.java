package com.sentinel.core.domain.event;

import java.time.Instant;
import java.util.UUID;

public class ProjectEvent {
    private final UUID id;
    private final UUID projectId;
    private final EventType type;
    private final String externalId;
    private final String title;
    private final String author;
    private final String url;
    private final String state;
    private final Instant occurredAt;
    private final Instant sourceUpdatedAt;
    private final Instant createdAt;

    public ProjectEvent(
            UUID id,
            UUID projectId,
            EventType type,
            String externalId,
            String title,
            String author,
            String url,
            String state,
            Instant occurredAt,
            Instant sourceUpdatedAt,
            Instant createdAt
    ) {
        this.id = id;
        this.projectId = projectId;
        this.type = type;
        this.externalId = externalId;
        this.title = title;
        this.author = author;
        this.url = url;
        this.state = state;
        this.occurredAt = occurredAt;
        this.sourceUpdatedAt = sourceUpdatedAt;
        this.createdAt = createdAt;
    }

    public static ProjectEvent create(
            UUID projectId,
            EventType type,
            String externalId,
            String title,
            String author,
            String url,
            String state,
            Instant occurredAt,
            Instant sourceUpdatedAt
    ) {
        if (type == null) {
            throw new IllegalArgumentException("O tipo do evento é obrigatório");
        }
        if (externalId == null || externalId.isBlank()) {
            throw new IllegalArgumentException("O identificador externo do evento é obrigatório");
        }
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("O título do evento é obrigatório");
        }
        if (occurredAt == null) {
            throw new IllegalArgumentException("A data do evento é obrigatória");
        }
        return new ProjectEvent(
                UUID.randomUUID(),
                projectId,
                type,
                externalId.trim(),
                title.trim(),
                author,
                url,
                state,
                occurredAt,
                sourceUpdatedAt != null ? sourceUpdatedAt : occurredAt,
                Instant.now()
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public EventType getType() {
        return type;
    }

    public String getExternalId() {
        return externalId;
    }

    public String getTitle() {
        return title;
    }

    public String getAuthor() {
        return author;
    }

    public String getUrl() {
        return url;
    }

    public String getState() {
        return state;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Instant getSourceUpdatedAt() {
        return sourceUpdatedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
