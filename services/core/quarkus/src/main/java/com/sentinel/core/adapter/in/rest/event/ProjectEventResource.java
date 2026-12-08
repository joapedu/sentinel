package com.sentinel.core.adapter.in.rest.event;

import com.sentinel.core.adapter.in.rest.support.CurrentUser;
import com.sentinel.core.application.event.ListEventsUseCase;
import com.sentinel.core.application.query.PendingEventsUseCase;
import com.sentinel.core.application.query.ProjectTimelineUseCase;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.history.HistoryAction;
import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/projects")
@Authenticated
@Consumes(MediaType.APPLICATION_JSON)
@Produces({MediaType.APPLICATION_JSON, "application/problem+json"})
@Tag(name = "Events", description = "Histórico do projeto, busca e vínculo de eventos com decisões técnicas")
public class ProjectEventResource {

    @Inject
    JsonWebToken token;

    @Inject
    ListEventsUseCase listEventsUseCase;

    @Inject
    ProjectTimelineUseCase projectTimelineUseCase;

    @Inject
    PendingEventsUseCase pendingEventsUseCase;

    @GET
    @Path("/{projectId}/events")
    @Operation(summary = "Eventos do projeto",
            description = "Lista paginada (mais recentes primeiro) dos eventos de todos os repositórios do projeto,"
                    + " com filtros por tipo e estado e busca textual em título, autor e número/hash.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Eventos retornados"),
            @APIResponse(responseCode = "400", description = "Filtro inválido"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto não encontrado")
    })
    public EventDtos.ProjectEventPageResponse list(
            @PathParam("projectId") UUID projectId,
            @Parameter(description = "Tipo: ISSUE, PULL_REQUEST ou COMMIT") @QueryParam("type") String type,
            @Parameter(description = "Estado: ABERTO, FECHADO ou MESCLADO") @QueryParam("state") String state,
            @Parameter(description = "Busca textual (título, autor, número ou hash)") @QueryParam("q") String q,
            @QueryParam("page") @DefaultValue("0") int page,
            @Parameter(description = "Tamanho da página (1 a 50)") @QueryParam("size") @DefaultValue("10") int size
    ) {
        return EventDtos.ProjectEventPageResponse.from(listEventsUseCase.execute(projectId, null,
                CurrentUser.id(token), EventType.fromString(type), EventState.fromFilter(state), q, page, size));
    }

    @GET
    @Path("/{projectId}/timeline")
    @Operation(summary = "Linha do tempo do projeto (C3)",
            description = "Ações registradas no histórico (gravado por triggers), da mais recente para a mais antiga.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Linha do tempo"),
            @APIResponse(responseCode = "400", description = "Filtro inválido"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto não encontrado")
    })
    public EventDtos.TimelinePageResponse timeline(
            @PathParam("projectId") UUID projectId,
            @Parameter(description = "Data inicial (AAAA-MM-DD)") @QueryParam("from") LocalDate from,
            @Parameter(description = "Data final (AAAA-MM-DD)") @QueryParam("to") LocalDate to,
            @Parameter(description = "Ações separadas por vírgula (ex.: DECISAO_REGISTRADA,EVENTO_VINCULADO)")
            @QueryParam("action") String action,
            @QueryParam("page") @DefaultValue("0") int page,
            @Parameter(description = "Tamanho da página (1 a 100)") @QueryParam("size") @DefaultValue("20") int size
    ) {
        return EventDtos.TimelinePageResponse.from(projectTimelineUseCase.execute(projectId, CurrentUser.id(token),
                from, to, HistoryAction.parseList(action), page, size));
    }

    @GET
    @Path("/{projectId}/pending-events")
    @Operation(summary = "PRs mesclados sem decisão (C5)",
            description = "Mudanças que entraram no código nos últimos N dias sem nenhuma decisão registrada"
                    + " (função SQL eventos_sem_decisao, índice parcial de PRs mesclados).")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "PRs pendentes de decisão"),
            @APIResponse(responseCode = "400", description = "Período inválido"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto não encontrado")
    })
    public List<EventDtos.PendingEventResponse> pending(
            @PathParam("projectId") UUID projectId,
            @Parameter(description = "Janela em dias (1 a 365)") @QueryParam("days") @DefaultValue("30") int days
    ) {
        return pendingEventsUseCase.execute(projectId, CurrentUser.id(token), days).stream()
                .map(EventDtos.PendingEventResponse::from)
                .toList();
    }
}
