package com.sentinel.core.adapter.in.rest.event;

import com.sentinel.core.adapter.in.rest.support.CurrentUser;
import com.sentinel.core.application.event.LinkDecisionEventUseCase;
import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/projects/{projectId}/decisions")
@Authenticated
@Consumes(MediaType.APPLICATION_JSON)
@Produces({MediaType.APPLICATION_JSON, "application/problem+json"})
@Tag(name = "Events", description = "Histórico do projeto, busca e vínculo de eventos com decisões técnicas")
public class DecisionEventResource {

    @Inject
    JsonWebToken token;

    @Inject
    LinkDecisionEventUseCase linkUseCase;

    @POST
    @Path("/{decisionId}/events")
    @Operation(summary = "Vincular evento a decisão (A8)",
            description = "Relaciona uma issue, PR ou commit do projeto a uma decisão. O vínculo não pode repetir"
                    + " (PK composta) e o evento precisa ser do mesmo projeto (trigger no banco).")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Evento vinculado"),
            @APIResponse(responseCode = "400", description = "Dados inválidos"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto, decisão ou evento não encontrado"),
            @APIResponse(responseCode = "409", description = "Vínculo já existe"),
            @APIResponse(responseCode = "422", description = "Evento de outro projeto")
    })
    public EventDtos.ProjectEventResponse link(
            @PathParam("projectId") UUID projectId,
            @PathParam("decisionId") UUID decisionId,
            @Valid @NotNull EventDtos.LinkEventRequest request
    ) {
        return EventDtos.ProjectEventResponse.from(
                linkUseCase.link(projectId, decisionId, request.eventId(), CurrentUser.id(token)));
    }

    @GET
    @Path("/{decisionId}/events")
    @Operation(summary = "Eventos vinculados à decisão", description = "Lista os eventos relacionados a uma decisão.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Eventos vinculados"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto ou decisão não encontrado")
    })
    public List<EventDtos.LinkedEventResponse> linked(
            @PathParam("projectId") UUID projectId,
            @PathParam("decisionId") UUID decisionId
    ) {
        return linkUseCase.list(projectId, decisionId, CurrentUser.id(token)).stream()
                .map(EventDtos.LinkedEventResponse::from)
                .toList();
    }
}
