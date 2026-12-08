package com.sentinel.core.adapter.in.rest.project;

import com.sentinel.core.application.project.ProjectOverview;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.repository.CodeRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

public final class ProjectDtos {
    private ProjectDtos() {
    }

    @Schema(name = "RepositoryResponse", description = "Repositório do GitHub vinculado ao projeto")
    public record RepositoryResponse(
            UUID id,
            UUID projectId,
            @Schema(example = "joapedu") String owner,
            @Schema(example = "sentinel") String name,
            @Schema(example = "joapedu/sentinel") String fullName,
            @Schema(example = "https://github.com/joapedu/sentinel") String url,
            @Schema(description = "Fim da última sincronização; nulo antes da primeira") Instant lastSyncedAt,
            Instant createdAt
    ) {
        public static RepositoryResponse from(CodeRepository r) {
            return new RepositoryResponse(r.getId(), r.getProjectId(), r.getOwner(), r.getName(), r.fullName(),
                    r.getUrl(), r.getLastSyncedAt(), r.getCreatedAt());
        }
    }

    @Schema(name = "ProjectResponse", description = "Projeto com seus repositórios e contagens (C6)")
    public record ProjectResponse(
            @Schema(required = true) UUID id,
            @Schema(required = true, example = "Sentinel") String name,
            @Schema(description = "Descrição do projeto") String description,
            @Schema(description = "Primeiro repositório vinculado (owner/repo). Mantido por compatibilidade;"
                    + " use repositories.", example = "joapedu/sentinel", deprecated = true) String githubRepo,
            List<RepositoryResponse> repositories,
            @Schema(description = "Quantidade de repositórios") long repositoryCount,
            @Schema(description = "Quantidade de decisões técnicas") long decisionCount,
            @Schema(required = true) Instant createdAt
    ) {
        public static ProjectResponse from(ProjectOverview overview) {
            List<RepositoryResponse> repositories = overview.repositories().stream()
                    .map(RepositoryResponse::from)
                    .toList();
            return new ProjectResponse(
                    overview.project().getId(),
                    overview.project().getName(),
                    overview.project().getDescription(),
                    repositories.isEmpty() ? null : repositories.get(0).fullName(),
                    repositories,
                    overview.repositoryCount(),
                    overview.decisionCount(),
                    overview.project().getCreatedAt());
        }
    }

    @Schema(name = "CreateProjectRequest", description = "Dados para cadastro de um projeto (A4)")
    public record CreateProjectRequest(
            @Schema(required = true, example = "Sentinel")
            @NotBlank(message = "O nome não pode estar em branco")
            @Size(min = 3, max = 120, message = "O nome deve ter de 3 a 120 caracteres")
            String name,
            @Schema(description = "Descrição opcional", example = "Memória técnica do projeto Sentinel")
            @Size(max = 1000, message = "A descrição deve ter no máximo 1000 caracteres")
            String description,
            @Schema(description = "Repositório GitHub a vincular já na criação (owner/repo)", example = "joapedu/sentinel")
            @Pattern(regexp = "^[A-Za-z0-9-]+/[A-Za-z0-9_.-]+$", message = "Use o formato owner/repo")
            @Size(max = 140, message = "O repositório deve ter no máximo 140 caracteres")
            String githubRepo
    ) {
    }

    @Schema(name = "LinkRepositoryRequest", description = "Repositório público do GitHub a vincular (A5)")
    public record LinkRepositoryRequest(
            @Schema(required = true, example = "joapedu")
            @NotBlank(message = "O dono é obrigatório")
            @Pattern(regexp = "^[A-Za-z0-9-]{1,39}$", message = "Dono: letras, números e hífen (até 39)")
            String owner,
            @Schema(required = true, example = "sentinel")
            @NotBlank(message = "O nome é obrigatório")
            @Pattern(regexp = "^[A-Za-z0-9_.-]{1,100}$", message = "Nome: letras, números, '.', '_' e '-' (até 100)")
            String name
    ) {
    }

    @Schema(name = "ProjectPageResponse", description = "Resposta paginada de projetos")
    public record ProjectPageResponse(
            List<ProjectResponse> items,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {
        public static ProjectPageResponse from(PageResult<ProjectOverview> pageResult) {
            return new ProjectPageResponse(
                    pageResult.items().stream().map(ProjectResponse::from).toList(),
                    pageResult.page(),
                    pageResult.size(),
                    pageResult.totalElements(),
                    pageResult.totalPages()
            );
        }
    }
}
