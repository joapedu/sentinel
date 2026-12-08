package com.sentinel.core.adapter.out.grpc;

import com.google.protobuf.Timestamp;
import com.sentinel.core.domain.common.exception.CollectorUnavailableException;
import com.sentinel.core.domain.common.exception.ExternalRepositoryNotFoundException;
import com.sentinel.core.domain.common.exception.InvalidRepositoryException;
import com.sentinel.core.domain.event.CollectedEvent;
import com.sentinel.core.domain.event.EventCollector;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.repository.RepositoryInfo;
import com.sentinel.grpc.collector.v1.CollectEventsRequest;
import com.sentinel.grpc.collector.v1.CollectEventsResponse;
import com.sentinel.grpc.collector.v1.Event;
import com.sentinel.grpc.collector.v1.GetRepositoryRequest;
import com.sentinel.grpc.collector.v1.GetRepositoryResponse;
import com.sentinel.grpc.collector.v1.GitHubCollectorServiceGrpc;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.quarkus.grpc.GrpcClient;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Adaptador da porta {@link EventCollector} sobre o serviço coletor em Go (gRPC).
 *
 * <p>Toda chamada tem prazo ({@code sentinel.collector.deadline}). Falhas de disponibilidade viram
 * {@link CollectorUnavailableException}, que a API traduz em 503 sem afetar as demais rotas.
 */
@ApplicationScoped
public class GrpcEventCollector implements EventCollector {

    private static final Logger LOG = Logger.getLogger(GrpcEventCollector.class);
    private static final String UNTITLED = "(sem título)";

    private final GitHubCollectorServiceGrpc.GitHubCollectorServiceBlockingStub stub;
    private final Duration deadline;

    @Inject
    public GrpcEventCollector(
            @GrpcClient("collector") GitHubCollectorServiceGrpc.GitHubCollectorServiceBlockingStub stub,
            @ConfigProperty(name = "sentinel.collector.deadline", defaultValue = "10s") Duration deadline
    ) {
        this.stub = stub;
        this.deadline = deadline;
    }

    @Override
    public List<CollectedEvent> collect(String repository, Instant since) {
        CollectEventsRequest.Builder request = CollectEventsRequest.newBuilder().setRepository(repository);
        if (since != null) {
            request.setSince(toTimestamp(since));
        }

        CollectEventsResponse response;
        try {
            response = stub
                    .withDeadlineAfter(deadline.toMillis(), TimeUnit.MILLISECONDS)
                    .collectEvents(request.build());
        } catch (StatusRuntimeException e) {
            throw translate(e, repository);
        }

        return response.getEventsList().stream()
                .map(GrpcEventCollector::toDomain)
                .flatMap(Optional::stream)
                .toList();
    }

    @Override
    public RepositoryInfo describe(String repository) {
        GetRepositoryResponse response;
        try {
            response = stub
                    .withDeadlineAfter(deadline.toMillis(), TimeUnit.MILLISECONDS)
                    .getRepository(GetRepositoryRequest.newBuilder().setRepository(repository).build());
        } catch (StatusRuntimeException e) {
            throw translate(e, repository);
        }
        String fullName = response.getFullName().isBlank() ? repository : response.getFullName();
        return new RepositoryInfo(fullName, response.getHtmlUrl(), response.getIsPrivate(), response.getDefaultBranch());
    }

    private RuntimeException translate(StatusRuntimeException e, String repository) {
        Status.Code code = e.getStatus().getCode();
        String description = e.getStatus().getDescription();
        switch (code) {
            case INVALID_ARGUMENT:
                return new InvalidRepositoryException(
                        description != null ? description : "Repositório inválido: " + repository);
            case NOT_FOUND:
                return new ExternalRepositoryNotFoundException(repository);
            case UNAVAILABLE:
            case DEADLINE_EXCEEDED:
            case RESOURCE_EXHAUSTED:
                LOG.warnf("Coletor indisponível para %s: %s %s", repository, code, description);
                return new CollectorUnavailableException(
                        "O serviço de coleta está indisponível (" + code + "). Tente novamente mais tarde.", e);
            default:
                LOG.errorf(e, "Falha inesperada do coletor para %s: %s", repository, code);
                return new CollectorUnavailableException("Falha no serviço de coleta (" + code + ").", e);
        }
    }

    /** Converte um evento do contrato; eventos sem tipo conhecido ou sem data são descartados. */
    static Optional<CollectedEvent> toDomain(Event e) {
        EventType type = switch (e.getType()) {
            case EVENT_TYPE_ISSUE -> EventType.ISSUE;
            case EVENT_TYPE_PULL_REQUEST -> EventType.PULL_REQUEST;
            case EVENT_TYPE_COMMIT -> EventType.COMMIT;
            default -> null;
        };
        if (type == null || e.getExternalId().isBlank() || !e.hasOccurredAt()) {
            LOG.debugf("Evento descartado por estar incompleto: tipo=%s id=%s", e.getType(), e.getExternalId());
            return Optional.empty();
        }
        Instant occurredAt = toInstant(e.getOccurredAt());
        Instant sourceUpdatedAt = e.hasSourceUpdatedAt() ? toInstant(e.getSourceUpdatedAt()) : occurredAt;
        return Optional.of(new CollectedEvent(
                type,
                e.getExternalId(),
                e.getTitle().isBlank() ? UNTITLED : e.getTitle(),
                blankToNull(e.getDescription()),
                blankToNull(e.getAuthor()),
                blankToNull(e.getUrl()),
                EventState.fromSource(e.getState()),
                occurredAt,
                sourceUpdatedAt));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static Instant toInstant(Timestamp ts) {
        return Instant.ofEpochSecond(ts.getSeconds(), ts.getNanos());
    }

    private static Timestamp toTimestamp(Instant instant) {
        return Timestamp.newBuilder().setSeconds(instant.getEpochSecond()).setNanos(instant.getNano()).build();
    }
}
