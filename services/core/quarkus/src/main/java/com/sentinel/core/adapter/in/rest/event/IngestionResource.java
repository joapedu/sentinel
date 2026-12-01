package com.sentinel.core.adapter.in.rest.event;

import com.sentinel.core.application.event.IngestEventsUseCase;
import com.sentinel.core.application.event.ListIngestionTargetsUseCase;
import com.sentinel.core.auth.InvalidCredentialsException;
import com.sentinel.core.domain.event.ProjectEvent;
import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/** Endpoints de uso interno do serviço de ingestão, autenticados pelo cabeçalho X-Ingestion-Token. */
@Path("/api/v1/ingestion")
@PermitAll
@Consumes(MediaType.APPLICATION_JSON)
@Produces({MediaType.APPLICATION_JSON, "application/problem+json"})
@Tag(name = "Ingestion", description = "Uso interno: coleta de eventos pelo serviço de ingestão")
public class IngestionResource {

    static final String TOKEN_HEADER = "X-Ingestion-Token";

    @ConfigProperty(name = "sentinel.ingestion.token")
    String expectedToken;

    @Inject
    ListIngestionTargetsUseCase listTargetsUseCase;

    @Inject
    IngestEventsUseCase ingestEventsUseCase;

    @GET
    @Path("/projects")
    @Operation(summary = "Listar projetos a coletar", description = "Retorna os projetos com repositório GitHub e a data da última sincronização.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Projetos a coletar"),
            @APIResponse(responseCode = "401", description = "Token de ingestão ausente ou inválido")
    })
    public List<EventDtos.IngestionTargetResponse> targets(@HeaderParam(TOKEN_HEADER) String token) {
        authorize(token);
        return listTargetsUseCase.execute().stream().map(EventDtos.IngestionTargetResponse::from).toList();
    }

    @POST
    @Path("/projects/{projectId}/events")
    @Operation(summary = "Ingerir eventos", description = "Recebe um lote de eventos normalizados. A operação é idempotente: repetir o envio atualiza os eventos existentes.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Lote processado"),
            @APIResponse(responseCode = "400", description = "Lote inválido"),
            @APIResponse(responseCode = "401", description = "Token de ingestão ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto não encontrado")
    })
    public EventDtos.IngestEventsResponse ingest(
            @HeaderParam(TOKEN_HEADER) String token,
            @PathParam("projectId") UUID projectId,
            @Valid @NotNull EventDtos.IngestEventsRequest request
    ) {
        authorize(token);
        List<ProjectEvent> events = request.events().stream().map(e -> e.toDomain(projectId)).toList();
        return EventDtos.IngestEventsResponse.from(ingestEventsUseCase.execute(projectId, events));
    }

    private void authorize(String token) {
        if (token == null || expectedToken == null || expectedToken.isBlank()
                || !MessageDigest.isEqual(
                        token.getBytes(StandardCharsets.UTF_8),
                        expectedToken.getBytes(StandardCharsets.UTF_8))) {
            throw new InvalidCredentialsException();
        }
    }
}
