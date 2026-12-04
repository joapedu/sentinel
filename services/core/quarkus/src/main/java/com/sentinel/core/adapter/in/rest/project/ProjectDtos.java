package com.sentinel.core.adapter.in.rest.project;

import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.project.Project;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ProjectDtos {
    private ProjectDtos() {
    }

    @Schema(name = "ProjectResponse", description = "Dados resumidos de um projeto")
    public record ProjectResponse(
            @Schema(description = "Identificador único do projeto", required = true)
            UUID id,
            @Schema(description = "Nome do projeto", required = true, example = "Sentinel")
            String name,
            @Schema(description = "Repositório GitHub monitorado (owner/repo)", example = "joapedu/sentinel")
            String githubRepo,
            @Schema(description = "Data e hora de criação", required = true)
            Instant createdAt
    ) {
        public static ProjectResponse from(Project project) {
            return new ProjectResponse(project.getId(), project.getName(), project.getGithubRepo(), project.getCreatedAt());
        }
    }

    @Schema(name = "CreateProjectRequest", description = "Dados para cadastro de um projeto")
    public record CreateProjectRequest(
            @Schema(description = "Nome do projeto", required = true, example = "Sentinel")
            @NotBlank(message = "O nome não pode estar em branco")
            @Size(max = 120, message = "O nome deve ter no máximo 120 caracteres")
            String name,
            @Schema(description = "Repositório GitHub no formato owner/repo", example = "joapedu/sentinel")
            @Pattern(regexp = "^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$", message = "Use o formato owner/repo")
            @Size(max = 200, message = "O repositório deve ter no máximo 200 caracteres")
            String githubRepo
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
        public static ProjectPageResponse from(PageResult<Project> pageResult) {
            List<ProjectResponse> dtos = pageResult.items().stream()
                    .map(ProjectResponse::from)
                    .toList();
            return new ProjectPageResponse(
                    dtos,
                    pageResult.page(),
                    pageResult.size(),
                    pageResult.totalElements(),
                    pageResult.totalPages()
            );
        }
    }
}
