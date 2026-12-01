package com.sentinel.core.adapter.in.rest.event;

import com.sentinel.core.application.event.ListEventsUseCase;
import com.sentinel.core.auth.InvalidCredentialsException;
import com.sentinel.core.domain.event.EventType;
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

    @GET
    @Path("/{projectId}/events")
    @Operation(summary = "Histórico e busca de eventos", description = "Lista paginada (mais recentes primeiro) de issues, pull requests e commits, com filtro por tipo e busca textual em título, autor e número/hash.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Eventos retornados"),
            @APIResponse(responseCode = "400", description = "Filtro inválido"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto não encontrado")
    })
    public EventDtos.ProjectEventPageResponse list(
            @PathParam("projectId") UUID projectId,
            @Parameter(description = "Tipo: ISSUE, PULL_REQUEST ou COMMIT") @QueryParam("type") String type,
            @Parameter(description = "Busca textual (título, autor, número ou hash)") @QueryParam("q") String q,
            @QueryParam("page") @DefaultValue("0") int page,
            @Parameter(description = "Tamanho da página (máx. 100)") @QueryParam("size") @DefaultValue("10") int size
    ) {
        return EventDtos.ProjectEventPageResponse.from(
                listEventsUseCase.execute(projectId, currentUserId(), EventType.fromString(type), q, page, size));
    }

    private UUID currentUserId() {
        String subject = token != null ? token.getSubject() : null;
        if (subject == null || subject.isBlank()) {
            throw new InvalidCredentialsException();
        }
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException e) {
            throw new InvalidCredentialsException();
        }
    }
}
