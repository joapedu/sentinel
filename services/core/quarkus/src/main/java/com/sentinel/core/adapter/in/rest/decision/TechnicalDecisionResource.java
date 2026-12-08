package com.sentinel.core.adapter.in.rest.decision;

import com.sentinel.core.adapter.in.rest.support.CurrentUser;
import com.sentinel.core.application.decision.CreateDecisionUseCase;
import com.sentinel.core.application.decision.GetDecisionContextUseCase;
import com.sentinel.core.application.decision.GetDecisionUseCase;
import com.sentinel.core.application.decision.ListDecisionsUseCase;
import com.sentinel.core.application.decision.UpdateDecisionUseCase;
import com.sentinel.core.application.query.SearchDecisionsUseCase;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.decision.DecisionStatus;
import com.sentinel.core.domain.decision.TechnicalDecision;
import com.sentinel.core.domain.event.EventType;
import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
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
import java.time.LocalDate;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/projects/{projectId}/decisions")
@Authenticated
@Consumes(MediaType.APPLICATION_JSON)
@Produces({MediaType.APPLICATION_JSON, "application/problem+json"})
@Tag(name = "Technical Decisions", description = "Decisões técnicas: registro, busca, contexto e alteração")
public class TechnicalDecisionResource {

    @Inject
    JsonWebToken token;

    @Inject
    CreateDecisionUseCase createDecisionUseCase;

    @Inject
    ListDecisionsUseCase listDecisionsUseCase;

    @Inject
    GetDecisionUseCase getDecisionUseCase;

    @Inject
    SearchDecisionsUseCase searchDecisionsUseCase;

    @Inject
    GetDecisionContextUseCase getDecisionContextUseCase;

    @Inject
    UpdateDecisionUseCase updateDecisionUseCase;

    @Context
    UriInfo uriInfo;

    @POST
    @Operation(summary = "Registrar decisão técnica (A7)",
            description = "Registra a decisão e, na mesma transação, os vínculos com os eventos informados e o histórico."
                    + " Se um evento não for do projeto, nada é gravado.")
    @APIResponses({
            @APIResponse(responseCode = "201", description = "Decisão registrada",
                    headers = @Header(name = "Location", description = "URI do recurso criado")),
            @APIResponse(responseCode = "400", description = "Dados da requisição inválidos"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto não encontrado para o usuário autenticado"),
            @APIResponse(responseCode = "422", description = "Evento inexistente, repetido ou de outro projeto")
    })
    public Response create(
            @Parameter(description = "ID do projeto", required = true) @PathParam("projectId") UUID projectId,
            @Valid @NotNull TechnicalDecisionDtos.CreateTechnicalDecisionRequest request
    ) {
        TechnicalDecision decision = createDecisionUseCase.execute(
                projectId,
                CurrentUser.id(token),
                request.title(),
                request.context(),
                request.description(),
                request.status(),
                request.author(),
                request.decisionDate(),
                request.eventIds()
        );
        URI location = uriInfo.getBaseUriBuilder()
                .path("api/v1/projects")
                .path(projectId.toString())
                .path("decisions")
                .path(decision.getId().toString())
                .build();
        return Response.created(location)
                .entity(TechnicalDecisionDtos.TechnicalDecisionResponse.from(decision))
                .build();
    }

    @GET
    @Operation(summary = "Listar decisões técnicas",
            description = "Lista paginada das decisões do projeto, com filtros por status e título.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Lista paginada de decisões"),
            @APIResponse(responseCode = "400", description = "Filtro inválido"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto não encontrado")
    })
    public TechnicalDecisionDtos.TechnicalDecisionPageResponse list(
            @Parameter(description = "ID do projeto", required = true) @PathParam("projectId") UUID projectId,
            @Parameter(description = "Número da página (0-indexed)") @QueryParam("page") @DefaultValue("0") int page,
            @Parameter(description = "Tamanho da página (máx. 100)") @QueryParam("size") @DefaultValue("10") int size,
            @Parameter(description = "Filtro por status (PROPOSED, ACCEPTED, DEPRECATED, REJECTED)") @QueryParam("status") String status,
            @Parameter(description = "Filtro parcial por texto no título") @QueryParam("title") String title
    ) {
        PageResult<TechnicalDecision> result = listDecisionsUseCase.execute(
                projectId, CurrentUser.id(token), DecisionStatus.fromString(status), title, page, size);
        return TechnicalDecisionDtos.TechnicalDecisionPageResponse.from(result);
    }

    @GET
    @Path("/search")
    @Operation(summary = "Buscar decisões por palavra-chave (C1)",
            description = "Busca textual em português (título, contexto e justificativa) pela função SQL buscar_decisoes,"
                    + " com índice GIN. Ordena por relevância e devolve o trecho da justificativa com os termos destacados.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Decisões encontradas"),
            @APIResponse(responseCode = "400", description = "Palavra-chave, período ou paginação inválidos"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto não encontrado")
    })
    public TechnicalDecisionDtos.DecisionSearchPageResponse search(
            @PathParam("projectId") UUID projectId,
            @Parameter(description = "Palavra-chave, de 2 a 100 caracteres (ex.: cache)", required = true)
            @QueryParam("q") String q,
            @Parameter(description = "Data inicial (AAAA-MM-DD)") @QueryParam("from") LocalDate from,
            @Parameter(description = "Data final (AAAA-MM-DD)") @QueryParam("to") LocalDate to,
            @Parameter(description = "Só decisões ligadas a este tipo de evento: ISSUE, PULL_REQUEST ou COMMIT")
            @QueryParam("eventType") String eventType,
            @Parameter(description = "Número da página (0-indexed)") @QueryParam("page") @DefaultValue("0") int page,
            @Parameter(description = "Tamanho da página (1 a 50)") @QueryParam("size") @DefaultValue("10") int size
    ) {
        return TechnicalDecisionDtos.DecisionSearchPageResponse.from(searchDecisionsUseCase.execute(
                projectId, CurrentUser.id(token), q, from, to, EventType.fromString(eventType), page, size));
    }

    @GET
    @Path("/{decisionId}")
    @Operation(summary = "Buscar decisão técnica por ID")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Decisão técnica encontrada"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto ou decisão não encontrada")
    })
    public TechnicalDecisionDtos.TechnicalDecisionResponse getById(
            @Parameter(description = "ID do projeto", required = true) @PathParam("projectId") UUID projectId,
            @Parameter(description = "ID da decisão técnica", required = true) @PathParam("decisionId") UUID decisionId
    ) {
        return TechnicalDecisionDtos.TechnicalDecisionResponse.from(
                getDecisionUseCase.execute(projectId, decisionId, CurrentUser.id(token)));
    }

    @GET
    @Path("/{decisionId}/context")
    @Operation(summary = "Ver contexto da decisão (C2)",
            description = "A decisão com as issues, PRs e commits ligados a ela, separados por tipo e ordenados por data.")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Contexto da decisão"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto ou decisão não encontrada")
    })
    public TechnicalDecisionDtos.DecisionContextResponse context(
            @PathParam("projectId") UUID projectId,
            @PathParam("decisionId") UUID decisionId
    ) {
        return TechnicalDecisionDtos.DecisionContextResponse.from(
                getDecisionContextUseCase.execute(projectId, decisionId, CurrentUser.id(token)));
    }

    @PATCH
    @Path("/{decisionId}")
    @Operation(summary = "Alterar decisão (A9)",
            description = "Altera título, contexto e/ou justificativa com a linha travada (SELECT ... FOR UPDATE)."
                    + " O valor antigo de cada campo alterado vai para o histórico (DECISAO_ALTERADA).")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Decisão alterada"),
            @APIResponse(responseCode = "400", description = "Nenhum campo informado ou campo inválido"),
            @APIResponse(responseCode = "401", description = "Token JWT ausente ou inválido"),
            @APIResponse(responseCode = "404", description = "Projeto ou decisão não encontrada")
    })
    public TechnicalDecisionDtos.TechnicalDecisionResponse update(
            @PathParam("projectId") UUID projectId,
            @PathParam("decisionId") UUID decisionId,
            @Valid @NotNull TechnicalDecisionDtos.UpdateTechnicalDecisionRequest request
    ) {
        return TechnicalDecisionDtos.TechnicalDecisionResponse.from(updateDecisionUseCase.execute(
                projectId, decisionId, CurrentUser.id(token), request.title(), request.context(), request.description()));
    }
}
