package com.sentinel.core.domain.event;

import java.time.Instant;
import java.util.UUID;

/** E4 — evento técnico (issue, pull request ou commit) de um repositório (R4). */
public class ProjectEvent {
    static final int MAX_TITLE = 500;
    static final String UNTITLED = "(sem título)";

    private final UUID id;
    private final UUID repositoryId;
    private final EventType type;
    private final String externalId;
    private final String title;
    private final String description;
    private final String author;
    private final String url;
    private final EventState state;
    private final Instant occurredAt;
    private final Instant sourceUpdatedAt;
    private final Instant createdAt;

    public ProjectEvent(
            UUID id,
            UUID repositoryId,
            EventType type,
            String externalId,
            String title,
            String description,
            String author,
            String url,
            EventState state,
            Instant occurredAt,
            Instant sourceUpdatedAt,
            Instant createdAt
    ) {
        this.id = id;
        this.repositoryId = repositoryId;
        this.type = type;
        this.externalId = externalId;
        this.title = title;
        this.description = description;
        this.author = author;
        this.url = url;
        this.state = state;
        this.occurredAt = occurredAt;
        this.sourceUpdatedAt = sourceUpdatedAt;
        this.createdAt = createdAt;
    }

    /**
     * Cria um evento aplicando as regras da carga (Entrega 2, "Problemas da fonte"):
     * sem id externo, sem data ou sem estado (issue/PR) o evento é inválido; título vazio vira
     * "(sem título)"; descrição vazia vira nula; commits nunca têm estado; só PR pode estar mesclado.
     */
    public static ProjectEvent create(
            UUID repositoryId,
            EventType type,
            String externalId,
            String title,
            String description,
            String author,
            String url,
            EventState state,
            Instant occurredAt,
            Instant sourceUpdatedAt
    ) {
        if (repositoryId == null) {
            throw new IllegalArgumentException("O repositório do evento é obrigatório");
        }
        if (type == null) {
            throw new IllegalArgumentException("O tipo do evento é obrigatório");
        }
        if (externalId == null || externalId.isBlank()) {
            throw new IllegalArgumentException("O identificador externo do evento é obrigatório");
        }
        if (occurredAt == null) {
            throw new IllegalArgumentException("A data do evento é obrigatória");
        }
        EventState resolvedState = type == EventType.COMMIT ? null : state;
        if (type != EventType.COMMIT && resolvedState == null) {
            throw new IllegalArgumentException("Issues e pull requests precisam de estado");
        }
        if (resolvedState == EventState.MESCLADO && type != EventType.PULL_REQUEST) {
            throw new IllegalArgumentException("Só pull requests podem estar mesclados");
        }
        String resolvedTitle = title == null || title.isBlank() ? UNTITLED : title.trim();
        if (resolvedTitle.length() > MAX_TITLE) {
            resolvedTitle = resolvedTitle.substring(0, MAX_TITLE);
        }
        return new ProjectEvent(
                UUID.randomUUID(),
                repositoryId,
                type,
                externalId.trim(),
                resolvedTitle,
                description == null || description.isBlank() ? null : description.trim(),
                blankToNull(author),
                blankToNull(url),
                resolvedState,
                occurredAt,
                sourceUpdatedAt != null ? sourceUpdatedAt : occurredAt,
                Instant.now()
        );
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getRepositoryId() {
        return repositoryId;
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

    public String getDescription() {
        return description;
    }

    public String getAuthor() {
        return author;
    }

    public String getUrl() {
        return url;
    }

    public EventState getState() {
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
