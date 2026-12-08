package com.sentinel.core.adapter.in.rest.event;

import com.sentinel.core.application.event.IngestEventsUseCase;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

public final class EventDtos {
    private EventDtos() {
    }

    @Schema(name = "SyncResponse", description = "Resultado da sincronização do histórico com o GitHub")
    public record SyncResponse(
            @Schema(description = "Eventos recebidos do coletor") int received,
            @Schema(description = "Eventos novos") int created,
            @Schema(description = "Eventos já conhecidos e atualizados") int updated
    ) {
        public static SyncResponse from(IngestEventsUseCase.Result result) {
            return new SyncResponse(result.received(), result.created(), result.updated());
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
