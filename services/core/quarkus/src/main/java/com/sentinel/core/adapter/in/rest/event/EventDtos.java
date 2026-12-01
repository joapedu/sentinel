package com.sentinel.core.adapter.in.rest.event;

import com.sentinel.core.application.event.IngestEventsUseCase;
import com.sentinel.core.application.event.ListIngestionTargetsUseCase;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

public final class EventDtos {
    private EventDtos() {
    }

    @Schema(name = "IngestEventItem", description = "Evento normalizado coletado de uma fonte externa")
    public record IngestEventItem(
            @NotNull(message = "O tipo é obrigatório") EventType type,
            @NotBlank(message = "O id externo é obrigatório") @Size(max = 100) String externalId,
            @NotBlank(message = "O título é obrigatório") @Size(max = 500) String title,
            @Size(max = 120) String author,
            @Size(max = 500) String url,
            @Size(max = 30) String state,
            @NotNull(message = "A data do evento é obrigatória") Instant occurredAt,
            Instant sourceUpdatedAt
    ) {
        public ProjectEvent toDomain(UUID projectId) {
            return ProjectEvent.create(projectId, type, externalId, title, author, url, state, occurredAt, sourceUpdatedAt);
        }
    }

    @Schema(name = "IngestEventsRequest", description = "Lote de eventos para ingestão idempotente")
    public record IngestEventsRequest(
            @NotEmpty(message = "Informe ao menos um evento")
            @Size(max = 500, message = "No máximo 500 eventos por requisição")
            List<@Valid @NotNull IngestEventItem> events
    ) {
    }

    @Schema(name = "IngestEventsResponse", description = "Resultado da ingestão")
    public record IngestEventsResponse(int received, int created, int updated) {
        public static IngestEventsResponse from(IngestEventsUseCase.Result result) {
            return new IngestEventsResponse(result.received(), result.created(), result.updated());
        }
    }

    @Schema(name = "IngestionTargetResponse", description = "Projeto com repositório a ser coletado")
    public record IngestionTargetResponse(UUID projectId, String githubRepo, Instant lastSyncedAt) {
        public static IngestionTargetResponse from(ListIngestionTargetsUseCase.Target target) {
            return new IngestionTargetResponse(target.projectId(), target.githubRepo(), target.lastSyncedAt());
        }
    }

    @Schema(name = "ProjectEventResponse", description = "Evento técnico (issue, pull request ou commit) do projeto")
    public record ProjectEventResponse(
            UUID id,
            UUID projectId,
            EventType type,
            String externalId,
            String title,
            String author,
            String url,
            String state,
            Instant occurredAt
    ) {
        public static ProjectEventResponse from(ProjectEvent e) {
            return new ProjectEventResponse(
                    e.getId(), e.getProjectId(), e.getType(), e.getExternalId(), e.getTitle(),
                    e.getAuthor(), e.getUrl(), e.getState(), e.getOccurredAt());
        }
    }

    @Schema(name = "ProjectEventPageResponse", description = "Resposta paginada de eventos")
    public record ProjectEventPageResponse(
            List<ProjectEventResponse> items,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {
        public static ProjectEventPageResponse from(PageResult<ProjectEvent> result) {
            return new ProjectEventPageResponse(
                    result.items().stream().map(ProjectEventResponse::from).toList(),
                    result.page(), result.size(), result.totalElements(), result.totalPages());
        }
    }

    @Schema(name = "LinkEventRequest", description = "Vínculo de um evento a uma decisão técnica")
    public record LinkEventRequest(@NotNull(message = "O id do evento é obrigatório") UUID eventId) {
    }
}
