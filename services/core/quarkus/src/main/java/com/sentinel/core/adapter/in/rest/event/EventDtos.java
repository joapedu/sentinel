package com.sentinel.core.adapter.in.rest.event;

import com.sentinel.core.application.event.IngestEventsUseCase;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.LinkedEvent;
import com.sentinel.core.domain.event.PendingEvent;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.history.HistoryAction;
import com.sentinel.core.domain.history.HistoryEntry;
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
            @Schema(description = "Eventos gravados nesta sincronização") int received,
            @Schema(description = "Eventos novos") int created,
            @Schema(description = "Eventos já conhecidos e atualizados") int updated
    ) {
        public static SyncResponse from(IngestEventsUseCase.Result result) {
            return new SyncResponse(result.received(), result.created(), result.updated());
        }
    }

    @Schema(name = "ProjectEventResponse", description = "Evento técnico (issue, pull request ou commit)")
    public record ProjectEventResponse(
            UUID id,
            UUID repositoryId,
            EventType type,
            @Schema(description = "Número da issue/PR ou SHA do commit") String externalId,
            String title,
            String description,
            String author,
            String url,
            @Schema(description = "ABERTO, FECHADO ou MESCLADO; nulo para commits") EventState state,
            Instant occurredAt
    ) {
        public static ProjectEventResponse from(ProjectEvent e) {
            return new ProjectEventResponse(
                    e.getId(), e.getRepositoryId(), e.getType(), e.getExternalId(), e.getTitle(),
                    e.getDescription(), e.getAuthor(), e.getUrl(), e.getState(), e.getOccurredAt());
        }
    }

    @Schema(name = "LinkedEventResponse", description = "Evento ligado a uma decisão (C2)")
    public record LinkedEventResponse(
            UUID id,
            @Schema(example = "joapedu/sentinel") String repository,
            EventType type,
            String externalId,
            String title,
            String author,
            String url,
            EventState state,
            Instant occurredAt,
            @Schema(description = "Quando o vínculo foi criado") Instant linkedAt
    ) {
        public static LinkedEventResponse from(LinkedEvent linked) {
            ProjectEvent e = linked.event();
            return new LinkedEventResponse(e.getId(), linked.repository(), e.getType(), e.getExternalId(),
                    e.getTitle(), e.getAuthor(), e.getUrl(), e.getState(), e.getOccurredAt(), linked.linkedAt());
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

    @Schema(name = "PendingEventResponse", description = "PR mesclado sem decisão ligada (C5)")
    public record PendingEventResponse(
            UUID eventId,
            String repository,
            @Schema(description = "Número do PR") String number,
            String title,
            String author,
            Instant occurredAt,
            String url
    ) {
        public static PendingEventResponse from(PendingEvent p) {
            return new PendingEventResponse(p.eventId(), p.repository(), p.number(), p.title(), p.author(),
                    p.occurredAt(), p.url());
        }
    }

    @Schema(name = "HistoryEntryResponse", description = "Ação registrada na linha do tempo do projeto (C3)")
    public record HistoryEntryResponse(
            UUID id,
            HistoryAction action,
            String description,
            @Schema(description = "Detalhes em JSON (valores antigos, totais da sincronização)") String details,
            Instant createdAt
    ) {
        public static HistoryEntryResponse from(HistoryEntry h) {
            return new HistoryEntryResponse(h.id(), h.action(), h.description(), h.details(), h.createdAt());
        }
    }

    @Schema(name = "TimelinePageResponse", description = "Linha do tempo paginada")
    public record TimelinePageResponse(
            List<HistoryEntryResponse> items,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {
        public static TimelinePageResponse from(PageResult<HistoryEntry> result) {
            return new TimelinePageResponse(
                    result.items().stream().map(HistoryEntryResponse::from).toList(),
                    result.page(), result.size(), result.totalElements(), result.totalPages());
        }
    }

    @Schema(name = "LinkEventRequest", description = "Vínculo de um evento a uma decisão técnica (A8)")
    public record LinkEventRequest(@NotNull(message = "O id do evento é obrigatório") UUID eventId) {
    }
}
