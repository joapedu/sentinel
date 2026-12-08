package com.sentinel.core.application.event;

import com.sentinel.core.domain.common.exception.ResourceNotFoundException;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import com.sentinel.core.domain.repository.CodeRepositoryRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.UUID;

/**
 * Grava um lote de eventos de um repositório de forma idempotente e atômica: o lote inteiro
 * entra ou nada entra (Entrega 2: "cada página de 100 itens é uma transação").
 */
@ApplicationScoped
public class IngestEventsUseCase {
    public record Result(int received, int created, int updated) {
        public Result plus(Result other) {
            return new Result(received + other.received, created + other.created, updated + other.updated);
        }
    }

    private final CodeRepositoryRepository codeRepositoryRepository;
    private final ProjectEventRepository eventRepository;

    @Inject
    public IngestEventsUseCase(CodeRepositoryRepository codeRepositoryRepository,
                               ProjectEventRepository eventRepository) {
        this.codeRepositoryRepository = codeRepositoryRepository;
        this.eventRepository = eventRepository;
    }

    @Transactional
    public Result execute(UUID repositoryId, List<ProjectEvent> events) {
        if (!codeRepositoryRepository.existsById(repositoryId)) {
            throw new ResourceNotFoundException("Repositório não encontrado com id: " + repositoryId);
        }
        int created = 0;
        for (ProjectEvent event : events) {
            if (eventRepository.upsert(event)) {
                created++;
            }
        }
        return new Result(events.size(), created, events.size() - created);
    }
}
