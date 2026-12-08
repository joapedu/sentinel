package com.sentinel.core.adapter.in.rest.decision;

import com.sentinel.core.adapter.in.rest.event.EventDtos;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.decision.DecisionContext;
import com.sentinel.core.domain.decision.DecisionSearchResult;
import com.sentinel.core.domain.decision.DecisionStatus;
import com.sentinel.core.domain.decision.TechnicalDecision;
import com.sentinel.core.domain.event.EventType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

public final class TechnicalDecisionDtos {
    private TechnicalDecisionDtos() {
    }

    @Schema(name = "CreateTechnicalDecisionRequest", description = "Dados para registrar uma decisão técnica (A7)")
    public record CreateTechnicalDecisionRequest(
            @Schema(description = "Título da decisão", required = true, example = "Utilizar PostgreSQL no módulo de pagamentos")
            @NotBlank(message = "O título não pode estar em branco")
            @Size(min = 5, max = 200, message = "O título deve ter de 5 a 200 caracteres")
            String title,

            @Schema(description = "Contexto: o problema que levou à decisão", example = "Pagamentos precisam de transações ACID.")
            @Size(max = 5000, message = "O contexto deve ter no máximo 5000 caracteres")
            String context,

            @Schema(description = "Justificativa da decisão", required = true,
                    example = "Necessidade de suporte a transações ACID e robustez relacional.")
            @NotBlank(message = "A justificativa não pode estar em branco")
            @Size(min = 10, max = 5000, message = "A justificativa deve ter de 10 a 5000 caracteres")
            String description,

            @Schema(description = "Status da decisão", required = true, example = "ACCEPTED",
                    enumeration = {"PROPOSED", "ACCEPTED", "DEPRECATED", "REJECTED"})
            @NotNull(message = "O status é obrigatório")
            DecisionStatus status,

            @Schema(description = "Autor ou responsável pela decisão", required = true, example = "Lucas Mangabeira")
            @NotBlank(message = "O autor não pode estar em branco")
            @Size(max = 120, message = "O autor deve ter no máximo 120 caracteres")
            String author,

            @Schema(description = "Data em que a decisão foi tomada (padrão: hoje; não pode ser futura)", example = "2026-10-02")
            @PastOrPresent(message = "A data da decisão não pode estar no futuro")
            LocalDate decisionDate,

            @Schema(description = "Eventos (issues, PRs, commits) do projeto a ligar à decisão, de 0 a 50, sem repetição")
            @Size(max = 50, message = "No máximo 50 eventos por decisão")
            List<UUID> eventIds
    ) {
    }

    @Schema(name = "UpdateTechnicalDecisionRequest", description = "Alteração de título, contexto e/ou justificativa (A9)")
    public record UpdateTechnicalDecisionRequest(
            @Size(min = 5, max = 200, message = "O título deve ter de 5 a 200 caracteres")
            String title,
            @Size(max = 5000, message = "O contexto deve ter no máximo 5000 caracteres")
            String context,
            @Size(min = 10, max = 5000, message = "A justificativa deve ter de 10 a 5000 caracteres")
            String description
    ) {
    }

    @Schema(name = "TechnicalDecisionResponse", description = "Representação detalhada de uma decisão técnica")
    public record TechnicalDecisionResponse(
            UUID id,
            UUID projectId,
            String title,
            String context,
            @Schema(description = "Justificativa") String description,
            DecisionStatus status,
            String author,
            LocalDate decisionDate,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static TechnicalDecisionResponse from(TechnicalDecision decision) {
            return new TechnicalDecisionResponse(
                    decision.getId(),
                    decision.getProjectId(),
                    decision.getTitle(),
                    decision.getContext(),
                    decision.getDescription(),
                    decision.getStatus(),
                    decision.getAuthor(),
                    decision.getDecisionDate(),
                    decision.getCreatedAt(),
                    decision.getUpdatedAt()
            );
        }
    }

    @Schema(name = "TechnicalDecisionPageResponse", description = "Resposta paginada de decisões técnicas")
    public record TechnicalDecisionPageResponse(
            List<TechnicalDecisionResponse> items,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {
        public static TechnicalDecisionPageResponse from(PageResult<TechnicalDecision> pageResult) {
            return new TechnicalDecisionPageResponse(
                    pageResult.items().stream().map(TechnicalDecisionResponse::from).toList(),
                    pageResult.page(),
                    pageResult.size(),
                    pageResult.totalElements(),
                    pageResult.totalPages()
            );
        }
    }

    @Schema(name = "DecisionSearchResultResponse", description = "Decisão encontrada pela busca por palavra-chave (C1)")
    public record DecisionSearchResultResponse(
            UUID id,
            String title,
            @Schema(description = "Trecho da justificativa com os termos entre <mark>") String snippet,
            LocalDate decisionDate,
            @Schema(description = "Quantidade de eventos ligados") long linkedEvents,
            @Schema(description = "Relevância calculada pelo ts_rank do PostgreSQL") double relevance
    ) {
        public static DecisionSearchResultResponse from(DecisionSearchResult r) {
            return new DecisionSearchResultResponse(r.id(), r.title(), r.snippet(), r.decisionDate(),
                    r.linkedEvents(), r.relevance());
        }
    }

    @Schema(name = "DecisionSearchPageResponse", description = "Resultado paginado da busca de decisões")
    public record DecisionSearchPageResponse(
            List<DecisionSearchResultResponse> items,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {
        public static DecisionSearchPageResponse from(PageResult<DecisionSearchResult> result) {
            return new DecisionSearchPageResponse(
                    result.items().stream().map(DecisionSearchResultResponse::from).toList(),
                    result.page(), result.size(), result.totalElements(), result.totalPages());
        }
    }

    @Schema(name = "DecisionContextResponse",
            description = "A decisão com os eventos ligados, separados por tipo e ordenados por data (C2)")
    public record DecisionContextResponse(
            TechnicalDecisionResponse decision,
            @Schema(description = "Eventos por tipo: ISSUE, PULL_REQUEST e COMMIT")
            Map<EventType, List<EventDtos.LinkedEventResponse>> events,
            int totalEvents
    ) {
        public static DecisionContextResponse from(DecisionContext context) {
            Map<EventType, List<EventDtos.LinkedEventResponse>> byType = new LinkedHashMap<>();
            for (EventType type : EventType.values()) {
                byType.put(type, new ArrayList<>());
            }
            context.events().forEach(linked ->
                    byType.get(linked.event().getType()).add(EventDtos.LinkedEventResponse.from(linked)));
            return new DecisionContextResponse(TechnicalDecisionResponse.from(context.decision()), byType,
                    context.events().size());
        }
    }
}
