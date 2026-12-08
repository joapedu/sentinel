package com.sentinel.core.adapter.in.rest.project;

import com.sentinel.core.adapter.in.rest.support.CurrentUser;
import com.sentinel.core.application.project.CreateProjectUseCase;
import com.sentinel.core.application.project.ProjectOverviewUseCase;
import com.sentinel.core.domain.project.Project;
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
import java.net.URI;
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
@Tag(name = "Projects", description = "Projetos do usuário autenticado")
public class ProjectResource {

    @Inject
    JsonWebToken token;

    @Inject
    ProjectOverviewUseCase projectOverviewUseCase;

    @Inject
    CreateProjectUseCase createProjectUseCase;

    @Context
    UriInfo uriInfo;

    @POST
    @Operation(summary = "Cadastrar projeto (A4)",
            description = "Cadastra um projeto do usuário. O nome não se repete entre os projetos do mesmo dono."
                    + " Opcionalmente já vincula um repositório público do GitHub (owner/repo), validado antes de gravar.")
    @APIResponses({
            @APIResponse(responseCode = "201", description = "Projeto criado"),
            @APIResponse(responseCode = "400", description = "Dados inválidos"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Repositório inexistente no GitHub"),
            @APIResponse(responseCode = "409", description = "Já existe um projeto com esse nome"),
            @APIResponse(responseCode = "422", description = "Repositório privado"),
            @APIResponse(responseCode = "503", description = "Coletor indisponível para validar o repositório")
    })
    public Response create(@Valid @NotNull ProjectDtos.CreateProjectRequest request) {
        UUID userId = CurrentUser.id(token);
        Project project = createProjectUseCase.execute(userId, request.name(), request.description(),
                request.githubRepo());
        URI location = uriInfo.getBaseUriBuilder().path("api/v1/projects").path(project.getId().toString()).build();
        return Response.created(location)
                .entity(ProjectDtos.ProjectResponse.from(projectOverviewUseCase.of(project)))
                .build();
    }

    @GET
    @Operation(summary = "Listar projetos (C6)",
            description = "Projetos do usuário com a quantidade de repositórios e de decisões, com filtro por nome.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Lista paginada de projetos"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido")
    })
    public ProjectDtos.ProjectPageResponse list(
            @Parameter(description = "Número da página (0-indexed)") @QueryParam("page") @DefaultValue("0") int page,
            @Parameter(description = "Tamanho da página (máx. 100)") @QueryParam("size") @DefaultValue("10") int size,
            @Parameter(description = "Filtro parcial pelo nome do projeto") @QueryParam("name") String name
    ) {
        return ProjectDtos.ProjectPageResponse.from(projectOverviewUseCase.list(CurrentUser.id(token), name, page, size));
    }

    @GET
    @Path("/{id}")
    @Operation(summary = "Buscar projeto por ID")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Projeto encontrado"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto não encontrado para este usuário")
    })
    public ProjectDtos.ProjectResponse getById(@Parameter(description = "ID do projeto") @PathParam("id") UUID id) {
        return ProjectDtos.ProjectResponse.from(projectOverviewUseCase.get(id, CurrentUser.id(token)));
    }
}
