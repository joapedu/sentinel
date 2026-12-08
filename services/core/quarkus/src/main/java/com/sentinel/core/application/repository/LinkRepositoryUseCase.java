package com.sentinel.core.application.repository;

import com.sentinel.core.domain.common.exception.DuplicateResourceException;
import com.sentinel.core.domain.common.exception.RepositoryPrivateException;
import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.event.EventCollector;
import com.sentinel.core.domain.project.ProjectRepository;
import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.domain.repository.CodeRepositoryRepository;
import com.sentinel.core.domain.repository.RepositoryInfo;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.UUID;

/**
 * A5 vincular_repositorio — confere no GitHub (pelo coletor) que o repositório existe e é público,
 * e só então grava. A consulta à rede acontece antes de qualquer transação, para o banco não
 * ficar travado esperando a resposta. O histórico REPOSITORIO_VINCULADO é gravado por trigger.
 */
@ApplicationScoped
public class LinkRepositoryUseCase {
    private final ProjectRepository projectRepository;
    private final CodeRepositoryRepository codeRepositoryRepository;
    private final EventCollector collector;

    @Inject
    public LinkRepositoryUseCase(ProjectRepository projectRepository,
                                 CodeRepositoryRepository codeRepositoryRepository,
                                 EventCollector collector) {
        this.projectRepository = projectRepository;
        this.codeRepositoryRepository = codeRepositoryRepository;
        this.collector = collector;
    }

    public CodeRepository execute(UUID projectId, UUID ownerId, String owner, String name) {
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        RepositoryInfo info = validate(projectId, owner, name);
        return codeRepositoryRepository.save(CodeRepository.create(projectId, info.owner(), info.name(), info.htmlUrl()));
    }

    /**
     * Valida na fonte externa sem gravar nada.
     *
     * @throws DuplicateResourceException se o repositório já estiver no projeto
     * @throws RepositoryPrivateException se for privado
     */
    public RepositoryInfo validate(UUID projectId, String owner, String name) {
        // Formato validado antes da rede (lança IllegalArgumentException → 400).
        CodeRepository.validateCoordinates(owner, name);
        if (projectId != null && codeRepositoryRepository.existsInProject(projectId, owner, name)) {
            throw new DuplicateResourceException("O repositório " + owner + "/" + name + " já está vinculado a este projeto");
        }
        RepositoryInfo info = collector.describe(owner + "/" + name);
        if (info.privateRepository()) {
            throw new RepositoryPrivateException(info.fullName());
        }
        return info;
    }

    public List<CodeRepository> list(UUID projectId, UUID ownerId) {
        projectRepository.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Projeto não encontrado com id: " + projectId));
        return codeRepositoryRepository.findByProjectId(projectId);
    }
}
