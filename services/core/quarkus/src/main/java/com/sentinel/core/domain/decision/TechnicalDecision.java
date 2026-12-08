package com.sentinel.core.domain.decision;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * E5 — decisão técnica de um projeto (R5).
 *
 * <p>{@code description} é a JUSTIFICATIVA da Entrega 2; {@code context} é o problema que levou à decisão.
 */
public class TechnicalDecision {
    private final UUID id;
    private final UUID projectId;
    private String title;
    private String context;
    private String description;
    private DecisionStatus status;
    private String author;
    private LocalDate decisionDate;
    private final Instant createdAt;
    private Instant updatedAt;

    public TechnicalDecision(
            UUID id,
            UUID projectId,
            String title,
            String context,
            String description,
            DecisionStatus status,
            String author,
            LocalDate decisionDate,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.projectId = projectId;
        this.title = title;
        this.context = context;
        this.description = description;
        this.status = status;
        this.author = author;
        this.decisionDate = decisionDate;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static TechnicalDecision create(
            UUID projectId,
            String title,
            String description,
            DecisionStatus status,
            String author,
            LocalDate decisionDate
    ) {
        return create(projectId, title, null, description, status, author, decisionDate);
    }

    public static TechnicalDecision create(
            UUID projectId,
            String title,
            String context,
            String description,
            DecisionStatus status,
            String author,
            LocalDate decisionDate
    ) {
        LocalDate date = decisionDate != null ? decisionDate : LocalDate.now();
        if (date.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("A data da decisão não pode estar no futuro");
        }
        Instant now = Instant.now();
        return new TechnicalDecision(
                UUID.randomUUID(),
                projectId,
                title,
                context == null || context.isBlank() ? null : context.trim(),
                description,
                status != null ? status : DecisionStatus.PROPOSED,
                author,
                date,
                now,
                now
        );
    }

    /**
     * A9 — altera título, contexto e/ou justificativa. Campos nulos ficam como estão; ao menos um
     * precisa vir. O valor antigo vai para o histórico (trigger no banco).
     */
    public void update(String newTitle, String newContext, String newDescription) {
        if (newTitle == null && newContext == null && newDescription == null) {
            throw new IllegalArgumentException("Informe ao menos um campo: title, context ou description");
        }
        if (newTitle != null) {
            this.title = newTitle.trim();
        }
        if (newContext != null) {
            this.context = newContext.isBlank() ? null : newContext.trim();
        }
        if (newDescription != null) {
            this.description = newDescription.trim();
        }
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public String getTitle() {
        return title;
    }

    public String getContext() {
        return context;
    }

    public String getDescription() {
        return description;
    }

    public DecisionStatus getStatus() {
        return status;
    }

    public String getAuthor() {
        return author;
    }

    public LocalDate getDecisionDate() {
        return decisionDate;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public void setStatus(DecisionStatus status) {
        this.status = status;
    }

    public void setAuthor(String author) {
        this.author = author;
    }

    public void setDecisionDate(LocalDate decisionDate) {
        this.decisionDate = decisionDate;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
