package com.sentinel.core.domain.project;

import java.time.Instant;
import java.util.UUID;

/** E2 — projeto de um usuário (R2). Os repositórios ficam em {@code CodeRepository} (E3). */
public class Project {
    private final UUID id;
    private String name;
    private final UUID ownerId;
    private final Instant createdAt;
    private String description;

    public Project(UUID id, String name, UUID ownerId, Instant createdAt) {
        this(id, name, ownerId, createdAt, null);
    }

    public Project(UUID id, String name, UUID ownerId, Instant createdAt, String description) {
        this.id = id;
        this.name = name;
        this.ownerId = ownerId;
        this.createdAt = createdAt;
        this.description = description;
    }

    public static Project create(String name, UUID ownerId) {
        return new Project(UUID.randomUUID(), name, ownerId, Instant.now());
    }

    public static Project createWithDescription(String name, UUID ownerId, String description) {
        String resolved = description == null || description.isBlank() ? null : description.trim();
        return new Project(UUID.randomUUID(), name, ownerId, Instant.now(), resolved);
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getDescription() {
        return description;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
