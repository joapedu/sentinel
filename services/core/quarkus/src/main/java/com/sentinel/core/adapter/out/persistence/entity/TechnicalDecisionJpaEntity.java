package com.sentinel.core.adapter.out.persistence.entity;

import com.sentinel.core.domain.decision.DecisionStatus;
import com.sentinel.core.domain.decision.TechnicalDecision;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Tabela {@code technical_decisions} (E5). A coluna gerada {@code search_vector} não é mapeada:
 * o banco a mantém sozinho a partir de título, contexto e justificativa.
 */
@Entity
@Table(name = "technical_decisions")
public class TechnicalDecisionJpaEntity {
    @Id
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    public ProjectJpaEntity project;

    @Column(nullable = false, length = 200)
    public String title;

    @Column(columnDefinition = "TEXT")
    public String context;

    /** Justificativa da decisão. */
    @Column(nullable = false, columnDefinition = "TEXT")
    public String description;

    @Column(nullable = false, length = 30)
    public String status;

    @Column(nullable = false, length = 120)
    public String author;

    @Column(name = "decision_date", nullable = false)
    public LocalDate decisionDate;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt;

    public TechnicalDecisionJpaEntity() {
    }

    public TechnicalDecision toDomain() {
        return new TechnicalDecision(
                this.id,
                this.project.id,
                this.title,
                this.context,
                this.description,
                DecisionStatus.valueOf(this.status),
                this.author,
                this.decisionDate,
                this.createdAt,
                this.updatedAt
        );
    }

    public static TechnicalDecisionJpaEntity fromDomain(TechnicalDecision domain, ProjectJpaEntity project) {
        TechnicalDecisionJpaEntity entity = new TechnicalDecisionJpaEntity();
        entity.id = domain.getId();
        entity.project = project;
        entity.createdAt = domain.getCreatedAt();
        entity.apply(domain);
        return entity;
    }

    public void apply(TechnicalDecision domain) {
        this.title = domain.getTitle();
        this.context = domain.getContext();
        this.description = domain.getDescription();
        this.status = domain.getStatus().name();
        this.author = domain.getAuthor();
        this.decisionDate = domain.getDecisionDate();
        this.updatedAt = domain.getUpdatedAt();
    }
}
