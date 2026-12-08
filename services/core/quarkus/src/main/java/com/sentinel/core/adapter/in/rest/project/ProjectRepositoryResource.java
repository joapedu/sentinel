package com.sentinel.core.adapter.in.rest.project;

import com.sentinel.core.adapter.in.rest.event.EventDtos;
import com.sentinel.core.adapter.in.rest.support.CurrentUser;
import com.sentinel.core.application.event.ListEventsUseCase;
import com.sentinel.core.application.event.SyncProjectEventsUseCase;
import com.sentinel.core.application.repository.LinkRepositoryUseCase;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.repository.CodeRepository;
import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/projects/{projectId}/repositories")
@Authenticated
@Consumes(MediaType.APPLICATION_JSON)
@Produces({MediaType.APPLICATION_JSON, "application/problem+json"})
@Tag(name = "Repositories", description = "Repositórios do GitHub vinculados ao projeto e seus eventos")
public class ProjectRepositoryResource {

    @Inject
    JsonWebToken token;

    @Inject
    LinkRepositoryUseCase linkRepositoryUseCase;

    @Inject
    SyncProjectEventsUseCase syncProjectEventsUseCase;

    @Inject
    ListEventsUseCase listEventsUseCase;

    @Context
    UriInfo uriInfo;

    @POST
    @Operation(summary = "Vincular repositório (A5)",
            description = "Confere no GitHub, pelo serviço coletor, que o repositório existe e é público; depois grava"
                    + " o repositório e o histórico (REPOSITORIO_VINCULADO) na mesma transação.")
    @APIResponses({
            @APIResponse(responseCode = "201", description = "Repositório vinculado"),
            @APIResponse(responseCode = "400", description = "Dono ou nome inválido"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto não encontrado ou repositório inexistente no GitHub"),
            @APIResponse(responseCode = "409", description = "Repositório já vinculado ao projeto"),
            @APIResponse(responseCode = "422", description = "Repositório privado"),
            @APIResponse(responseCode = "503", description = "Coletor indisponível")
    })
    public Response link(@PathParam("projectId") UUID projectId,
                         @Valid @NotNull ProjectDtos.LinkRepositoryRequest request) {
        CodeRepository repository = linkRepositoryUseCase.execute(projectId, CurrentUser.id(token),
                request.owner(), request.name());
        return Response.created(uriInfo.getAbsolutePathBuilder().path(repository.getId().toString()).build())
                .entity(ProjectDtos.RepositoryResponse.from(repository))
                .build();
    }

    @GET
    @Operation(summary = "Listar repositórios do projeto")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Repositórios vinculados"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto não encontrado")
    })
    public List<ProjectDtos.RepositoryResponse> list(@PathParam("projectId") UUID projectId) {
        return linkRepositoryUseCase.list(projectId, CurrentUser.id(token)).stream()
                .map(ProjectDtos.RepositoryResponse::from)
                .toList();
    }

    @POST
    @Path("/{repositoryId}/sync")
    @Consumes(MediaType.WILDCARD) // sem corpo: não exige Content-Type JSON (evita 415)
    @Operation(summary = "Sincronizar repositório (A6)",
            description = "Busca no GitHub (serviço Go, gRPC) o que mudou desde a última sincronização e grava em lotes"
                    + " de 100, com upsert idempotente. Só uma sincronização por repositório de cada vez.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Repositório sincronizado"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto ou repositório não encontrado"),
            @APIResponse(responseCode = "409", description = "Sincronização em andamento ou feita há menos de 10 minutos"),
            @APIResponse(responseCode = "503", description = "Coletor indisponível")
    })
    public EventDtos.SyncResponse sync(@PathParam("projectId") UUID projectId,
                                       @PathParam("repositoryId") UUID repositoryId) {
        return EventDtos.SyncResponse.from(syncProjectEventsUseCase.execute(projectId, repositoryId,
                CurrentUser.id(token)));
    }

    @GET
    @Path("/{repositoryId}/events")
    @Operation(summary = "Listar eventos do repositório (C4)",
            description = "Eventos importados do repositório, do mais recente, com filtros por tipo, estado e texto.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Eventos do repositório"),
            @APIResponse(responseCode = "400", description = "Filtro inválido"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto ou repositório não encontrado")
    })
    public EventDtos.ProjectEventPageResponse events(
            @PathParam("projectId") UUID projectId,
            @PathParam("repositoryId") UUID repositoryId,
            @Parameter(description = "ISSUE, PULL_REQUEST ou COMMIT") @QueryParam("type") String type,
            @Parameter(description = "ABERTO, FECHADO ou MESCLADO") @QueryParam("state") String state,
            @Parameter(description = "Texto de 2 a 100 caracteres no título, autor ou número") @QueryParam("q") String q,
            @QueryParam("page") @DefaultValue("0") int page,
            @Parameter(description = "Tamanho da página (1 a 50)") @QueryParam("size") @DefaultValue("20") int size
    ) {
        return EventDtos.ProjectEventPageResponse.from(listEventsUseCase.execute(projectId, repositoryId,
                CurrentUser.id(token), EventType.fromString(type), EventState.fromFilter(state), q, page, size));
    }
}
