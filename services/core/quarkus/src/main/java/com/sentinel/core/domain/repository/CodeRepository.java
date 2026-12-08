package com.sentinel.core.domain.repository;

import java.time.Instant;
import java.util.UUID;

/** E3 — repositório do GitHub vinculado a um projeto (R3). */
public class CodeRepository {
    private final UUID id;
    private final UUID projectId;
    private final String owner;
    private final String name;
    private final String url;
    private final Instant lastSyncedAt;
    private final Instant createdAt;

    public CodeRepository(UUID id, UUID projectId, String owner, String name, String url,
                          Instant lastSyncedAt, Instant createdAt) {
        this.id = id;
        this.projectId = projectId;
        this.owner = owner;
        this.name = name;
        this.url = url;
        this.lastSyncedAt = lastSyncedAt;
        this.createdAt = createdAt;
    }

    public static CodeRepository create(UUID projectId, String owner, String name, String url) {
        if (projectId == null) {
            throw new IllegalArgumentException("O projeto do repositório é obrigatório");
        }
        validateCoordinates(owner, name);
        String resolvedUrl = url == null || url.isBlank() ? "https://github.com/" + owner + "/" + name : url;
        return new CodeRepository(UUID.randomUUID(), projectId, owner, name, resolvedUrl, null, Instant.now());
    }

    /** Mesmas regras dos CHECKs da tabela repositories (dono até 39, nome até 100). */
    public static void validateCoordinates(String owner, String name) {
        if (owner == null || !owner.matches("^[A-Za-z0-9-]{1,39}$")) {
            throw new IllegalArgumentException("Dono do repositório inválido: use letras, números e hífen (até 39)");
        }
        if (name == null || !name.matches("^[A-Za-z0-9_.-]{1,100}$")) {
            throw new IllegalArgumentException("Nome do repositório inválido: use letras, números, '.', '_' e '-'");
        }
    }

    /** owner/name, o formato usado pela API do GitHub e pelo coletor. */
    public String fullName() {
        return owner + "/" + name;
    }

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public String getOwner() {
        return owner;
    }

    public String getName() {
        return name;
    }

    public String getUrl() {
        return url;
    }

    public Instant getLastSyncedAt() {
        return lastSyncedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
