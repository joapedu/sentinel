package com.sentinel.core.adapter.in.rest.event;

import com.sentinel.core.adapter.in.rest.problem.ProblemDetails;
import com.sentinel.core.application.event.SyncProjectEventsUseCase;
import com.sentinel.core.auth.InvalidCredentialsException;
import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/projects")
@Authenticated
@Produces({MediaType.APPLICATION_JSON, ProblemDetails.MEDIA_TYPE})
@Tag(name = "Events", description = "Histórico do projeto, busca e vínculo de eventos com decisões técnicas")
public class ProjectSyncResource {

    @Inject
    JsonWebToken token;

    @Inject
    SyncProjectEventsUseCase syncProjectEventsUseCase;

    @POST
    @Path("/{projectId}/sync")
    @Operation(
            summary = "Sincronizar histórico com o GitHub",
            description = "Pede ao serviço coletor (Go, via gRPC) as issues, pull requests e commits alterados desde a "
                    + "última sincronização e os grava de forma idempotente. Se o coletor estiver fora do ar, responde "
                    + "503; as demais rotas da API não são afetadas.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Histórico sincronizado",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON,
                            schema = @Schema(implementation = EventDtos.SyncResponse.class))),
            @APIResponse(responseCode = "400", description = "Projeto sem repositório GitHub configurado",
                    content = @Content(mediaType = ProblemDetails.MEDIA_TYPE,
                            schema = @Schema(implementation = ProblemDetails.class))),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto não encontrado ou repositório inexistente no GitHub"),
            @APIResponse(responseCode = "422", description = "Repositório recusado pelo coletor"),
            @APIResponse(responseCode = "503", description = "Serviço coletor indisponível ou sem resposta no prazo")
    })
    public EventDtos.SyncResponse sync(@Parameter(description = "ID do projeto") @PathParam("projectId") UUID projectId) {
        return EventDtos.SyncResponse.from(syncProjectEventsUseCase.execute(projectId, currentUserId()));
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
