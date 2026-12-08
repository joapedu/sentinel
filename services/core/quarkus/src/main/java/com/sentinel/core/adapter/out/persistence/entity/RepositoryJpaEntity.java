package com.sentinel.core.adapter.out.persistence.entity;

import com.sentinel.core.domain.repository.CodeRepository;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Tabela {@code repositories} (E3). */
@Entity
@Table(name = "repositories")
public class RepositoryJpaEntity {
    @Id
    public UUID id;

    @Column(name = "project_id", nullable = false)
    public UUID projectId;

    @Column(nullable = false, length = 39)
    public String owner;

    @Column(nullable = false, length = 100)
    public String name;

    @Column(nullable = false, length = 500)
    public String url;

    @Column(name = "last_synced_at")
    public Instant lastSyncedAt;

    @Column(name = "sync_started_at")
    public Instant syncStartedAt;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;

    public RepositoryJpaEntity() {
    }

    public CodeRepository toDomain() {
        return new CodeRepository(id, projectId, owner, name, url, lastSyncedAt, createdAt);
    }

    public static RepositoryJpaEntity fromDomain(CodeRepository domain) {
        RepositoryJpaEntity entity = new RepositoryJpaEntity();
        entity.id = domain.getId();
        entity.projectId = domain.getProjectId();
        entity.owner = domain.getOwner();
        entity.name = domain.getName();
        entity.url = domain.getUrl();
        entity.lastSyncedAt = domain.getLastSyncedAt();
        entity.createdAt = domain.getCreatedAt();
        return entity;
    }

    public String fullName() {
        return owner + "/" + name;
    }
}
