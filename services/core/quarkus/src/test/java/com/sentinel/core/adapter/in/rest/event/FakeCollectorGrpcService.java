package com.sentinel.core.adapter.in.rest.event;

import com.google.protobuf.Timestamp;
import com.sentinel.grpc.collector.v1.CollectEventsRequest;
import com.sentinel.grpc.collector.v1.CollectEventsResponse;
import com.sentinel.grpc.collector.v1.Event;
import com.sentinel.grpc.collector.v1.EventType;
import com.sentinel.grpc.collector.v1.GetRepositoryRequest;
import com.sentinel.grpc.collector.v1.GetRepositoryResponse;
import com.sentinel.grpc.collector.v1.GitHubCollectorServiceGrpc;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import io.quarkus.grpc.GrpcService;
import io.smallrye.common.annotation.Blocking;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coletor falso para os testes {@code @QuarkusTest}: roda no servidor gRPC de teste do Quarkus
 * (porta 9001) e responde conforme o repositório pedido.
 *
 * <ul>
 *   <li>{@code joapedu/sentinel}: três eventos (issue, PR e commit);</li>
 *   <li>{@code owner/missing}: NOT_FOUND; {@code owner/invalid}: INVALID_ARGUMENT;</li>
 *   <li>{@code owner/slow}: demora mais que o prazo do cliente (DEADLINE_EXCEEDED).</li>
 *   <li>{@code owner/private}: repositório privado em GetRepository.</li>
 * </ul>
 */
@GrpcService
public class FakeCollectorGrpcService extends GitHubCollectorServiceGrpc.GitHubCollectorServiceImplBase {

    static final String REPO = "joapedu/sentinel";
    static final Map<String, CollectEventsRequest> LAST_REQUESTS = new ConcurrentHashMap<>();

    @Override
    @Blocking
    public void collectEvents(CollectEventsRequest request, StreamObserver<CollectEventsResponse> observer) {
        LAST_REQUESTS.put(request.getRepository(), request);
        switch (request.getRepository()) {
            case "owner/missing" -> observer.onError(Status.NOT_FOUND.withDescription("não existe").asRuntimeException());
            case "owner/invalid" -> observer.onError(
                    Status.INVALID_ARGUMENT.withDescription("repositório recusado").asRuntimeException());
            case "owner/slow" -> {
                sleep(3_000);
                observer.onNext(CollectEventsResponse.getDefaultInstance());
                observer.onCompleted();
            }
            default -> {
                observer.onNext(CollectEventsResponse.newBuilder()
                        .addEvents(event(EventType.EVENT_TYPE_ISSUE, "1", "Escolher banco de dados", "2026-11-02T10:00:00Z"))
                        .addEvents(event(EventType.EVENT_TYPE_PULL_REQUEST, "44", "Adota biblioteca X", "2026-11-03T10:00:00Z"))
                        .addEvents(event(EventType.EVENT_TYPE_COMMIT, "abc123", "feat: adiciona flyway", "2026-11-04T10:00:00Z"))
                        .build());
                observer.onCompleted();
            }
        }
    }

    @Override
    @Blocking
    public void getRepository(GetRepositoryRequest request, StreamObserver<GetRepositoryResponse> observer) {
        String repository = request.getRepository();
        switch (repository) {
            case "owner/missing" -> observer.onError(Status.NOT_FOUND.withDescription("não existe").asRuntimeException());
            case "owner/invalid" -> observer.onError(
                    Status.INVALID_ARGUMENT.withDescription("repositório recusado").asRuntimeException());
            default -> {
                observer.onNext(GetRepositoryResponse.newBuilder()
                        .setFullName(repository)
                        .setHtmlUrl("https://github.com/" + repository)
                        .setIsPrivate("owner/private".equals(repository))
                        .setDefaultBranch("main")
                        .build());
                observer.onCompleted();
            }
        }
    }

    private static Event event(EventType type, String id, String title, String updatedAt) {
        Instant updated = Instant.parse(updatedAt);
        return Event.newBuilder()
                .setType(type)
                .setExternalId(id)
                .setTitle(title)
                .setDescription("Descrição de " + title)
                .setAuthor("joapedu")
                .setUrl("https://github.com/" + REPO + "/x/" + id)
                .setState(type == EventType.EVENT_TYPE_COMMIT ? "" : "open")
                .setOccurredAt(ts(updated.minusSeconds(3600)))
                .setSourceUpdatedAt(ts(updated))
                .build();
    }

    private static Timestamp ts(Instant i) {
        return Timestamp.newBuilder().setSeconds(i.getEpochSecond()).setNanos(i.getNano()).build();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
