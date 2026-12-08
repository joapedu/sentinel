package com.sentinel.core.adapter.out.grpc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.protobuf.Timestamp;
import com.sentinel.core.domain.common.exception.CollectorUnavailableException;
import com.sentinel.core.domain.common.exception.ExternalRepositoryNotFoundException;
import com.sentinel.core.domain.common.exception.InvalidRepositoryException;
import com.sentinel.core.domain.event.CollectedEvent;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.repository.RepositoryInfo;
import com.sentinel.grpc.collector.v1.CollectEventsRequest;
import com.sentinel.grpc.collector.v1.CollectEventsResponse;
import com.sentinel.grpc.collector.v1.Event;
import com.sentinel.grpc.collector.v1.GetRepositoryRequest;
import com.sentinel.grpc.collector.v1.GetRepositoryResponse;
import com.sentinel.grpc.collector.v1.GitHubCollectorServiceGrpc;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Cliente gRPC da API contra um servidor gRPC real (local, porta efêmera) que imita o coletor Go:
 * conversão das mensagens, prazo da chamada e tradução dos códigos de status.
 */
class GrpcEventCollectorTest {

    private static final Duration DEADLINE = Duration.ofMillis(300);

    /** Coletor falso: a resposta de cada teste é programada em {@link #responder}. */
    private static final class FakeCollectorService extends GitHubCollectorServiceGrpc.GitHubCollectorServiceImplBase {
        final AtomicReference<CollectEventsRequest> lastRequest = new AtomicReference<>();
        volatile Function<CollectEventsRequest, CollectEventsResponse> responder =
                r -> CollectEventsResponse.getDefaultInstance();

        @Override
        public void getRepository(GetRepositoryRequest request, StreamObserver<GetRepositoryResponse> observer) {
            if ("o/missing".equals(request.getRepository())) {
                observer.onError(Status.NOT_FOUND.asRuntimeException());
                return;
            }
            observer.onNext(GetRepositoryResponse.newBuilder()
                    .setFullName("O/R").setHtmlUrl("https://github.com/O/R").setIsPrivate(true).build());
            observer.onCompleted();
        }

        @Override
        public void collectEvents(CollectEventsRequest request, StreamObserver<CollectEventsResponse> observer) {
            lastRequest.set(request);
            try {
                observer.onNext(responder.apply(request));
                observer.onCompleted();
            } catch (io.grpc.StatusRuntimeException e) {
                observer.onError(e);
            }
        }
    }

    private FakeCollectorService service;
    private Server server;
    private ManagedChannel channel;
    private GrpcEventCollector collector;

    @BeforeEach
    void setUp() throws IOException {
        service = new FakeCollectorService();
        server = ServerBuilder.forPort(0).addService(service).build().start();
        channel = ManagedChannelBuilder.forAddress("localhost", server.getPort()).usePlaintext().build();
        collector = new GrpcEventCollector(GitHubCollectorServiceGrpc.newBlockingStub(channel), DEADLINE);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        channel.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
        server.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
    }

    private static Timestamp ts(String iso) {
        Instant i = Instant.parse(iso);
        return Timestamp.newBuilder().setSeconds(i.getEpochSecond()).setNanos(i.getNano()).build();
    }

    @Test
    void sendsRepositoryAndSinceAndConvertsEvents() {
        service.responder = r -> CollectEventsResponse.newBuilder()
                .addEvents(Event.newBuilder().setType(com.sentinel.grpc.collector.v1.EventType.EVENT_TYPE_PULL_REQUEST)
                        .setExternalId("44").setTitle("Adota X").setDescription("corpo").setAuthor("ana").setState("merged")
                        .setOccurredAt(ts("2026-11-02T10:00:00Z")).setSourceUpdatedAt(ts("2026-11-03T10:00:00Z")))
                .addEvents(Event.newBuilder().setType(com.sentinel.grpc.collector.v1.EventType.EVENT_TYPE_COMMIT)
                        .setExternalId("abc").setTitle("").setOccurredAt(ts("2026-11-04T10:00:00Z")))
                .addEvents(Event.newBuilder().setType(com.sentinel.grpc.collector.v1.EventType.EVENT_TYPE_UNSPECIFIED)
                        .setExternalId("x").setTitle("descartado").setOccurredAt(ts("2026-11-04T10:00:00Z")))
                .build();

        List<CollectedEvent> events = collector.collect("joapedu/sentinel", Instant.parse("2026-11-01T00:00:00Z"));

        CollectEventsRequest sent = service.lastRequest.get();
        assertEquals("joapedu/sentinel", sent.getRepository());
        assertEquals(ts("2026-11-01T00:00:00Z"), sent.getSince());

        assertEquals(2, events.size());
        CollectedEvent pr = events.get(0);
        assertEquals(EventType.PULL_REQUEST, pr.type());
        assertEquals("44", pr.externalId());
        assertEquals(EventState.MESCLADO, pr.state());
        assertEquals("corpo", pr.description());
        assertEquals(Instant.parse("2026-11-03T10:00:00Z"), pr.sourceUpdatedAt());
        CollectedEvent commit = events.get(1);
        assertEquals(EventType.COMMIT, commit.type());
        assertEquals("(sem título)", commit.title());
        assertEquals(commit.occurredAt(), commit.sourceUpdatedAt());
        assertEquals(null, commit.state());
    }

    @Test
    void describesRepositoryWithDeadlineAndTranslatesNotFound() {
        RepositoryInfo info = collector.describe("o/r");
        assertEquals("O/R", info.fullName());
        assertEquals("O", info.owner());
        assertEquals("R", info.name());
        assertTrue(info.privateRepository());

        assertThrows(ExternalRepositoryNotFoundException.class, () -> collector.describe("o/missing"));
    }

    @Test
    void nullSinceIsNotSent() {
        collector.collect("o/r", null);
        assertFalse(service.lastRequest.get().hasSince());
    }

    @Test
    void slowCollectorHitsDeadlineAndBecomesUnavailable() {
        service.responder = r -> {
            try {
                Thread.sleep(3_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return CollectEventsResponse.getDefaultInstance();
        };

        long start = System.nanoTime();
        CollectorUnavailableException e = assertThrows(CollectorUnavailableException.class,
                () -> collector.collect("o/r", null));
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

        assertTrue(e.getMessage().contains("DEADLINE_EXCEEDED"), e.getMessage());
        assertTrue(elapsedMillis < 2_000, "o prazo não foi respeitado: " + elapsedMillis + " ms");
    }

    @Test
    void translatesStatusCodesToDomainExceptions() {
        service.responder = r -> {
            throw Status.INVALID_ARGUMENT.withDescription("use owner/repo").asRuntimeException();
        };
        InvalidRepositoryException invalid = assertThrows(InvalidRepositoryException.class,
                () -> collector.collect("ruim", null));
        assertEquals("use owner/repo", invalid.getMessage());

        service.responder = r -> {
            throw Status.NOT_FOUND.asRuntimeException();
        };
        assertThrows(ExternalRepositoryNotFoundException.class, () -> collector.collect("o/missing", null));

        service.responder = r -> {
            throw Status.RESOURCE_EXHAUSTED.asRuntimeException();
        };
        assertThrows(CollectorUnavailableException.class, () -> collector.collect("o/r", null));

        service.responder = r -> {
            throw Status.INTERNAL.asRuntimeException();
        };
        assertThrows(CollectorUnavailableException.class, () -> collector.collect("o/r", null));
    }

    @Test
    void collectorDownBecomesUnavailable() throws InterruptedException {
        server.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);

        CollectorUnavailableException e = assertThrows(CollectorUnavailableException.class,
                () -> collector.collect("o/r", null));
        assertTrue(e.getMessage().contains("UNAVAILABLE"), e.getMessage());
    }
}
