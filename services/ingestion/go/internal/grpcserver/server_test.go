package grpcserver

import (
	"context"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net"
	"testing"
	"time"

	"google.golang.org/grpc"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/credentials/insecure"
	"google.golang.org/grpc/health"
	healthpb "google.golang.org/grpc/health/grpc_health_v1"
	"google.golang.org/grpc/status"
	"google.golang.org/grpc/test/bufconn"
	"google.golang.org/protobuf/types/known/timestamppb"

	collectorv1 "github.com/joapedu/sentinel/services/ingestion/gen/sentinel/collector/v1"
	"github.com/joapedu/sentinel/services/ingestion/internal/collector"
)

type fakeCollector struct {
	collect  func(ctx context.Context, repo string, since time.Time) ([]collector.Event, error)
	describe func(ctx context.Context, repo string) (collector.Repository, error)
}

func (f fakeCollector) Collect(ctx context.Context, repo string, since time.Time) ([]collector.Event, error) {
	return f.collect(ctx, repo, since)
}

func (f fakeCollector) Describe(ctx context.Context, repo string) (collector.Repository, error) {
	return f.describe(ctx, repo)
}

// dial sobe um servidor gRPC real em memória (bufconn) e devolve um cliente.
func dial(t *testing.T, c Collector) (collectorv1.GitHubCollectorServiceClient, healthpb.HealthClient) {
	t.Helper()
	lis := bufconn.Listen(1 << 20)
	srv := grpc.NewServer()
	collectorv1.RegisterGitHubCollectorServiceServer(srv, New(c, slog.New(slog.NewTextHandler(io.Discard, nil))))
	healthpb.RegisterHealthServer(srv, health.NewServer())
	go func() { _ = srv.Serve(lis) }()
	t.Cleanup(srv.Stop)

	conn, err := grpc.NewClient("passthrough:///bufnet",
		grpc.WithContextDialer(func(ctx context.Context, _ string) (net.Conn, error) { return lis.DialContext(ctx) }),
		grpc.WithTransportCredentials(insecure.NewCredentials()),
	)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = conn.Close() })
	return collectorv1.NewGitHubCollectorServiceClient(conn), healthpb.NewHealthClient(conn)
}

func TestCollectEventsConvertsRequestAndResponse(t *testing.T) {
	since := time.Date(2026, 11, 1, 0, 0, 0, 0, time.UTC)
	occurred := time.Date(2026, 11, 2, 10, 0, 0, 0, time.UTC)
	var gotRepo string
	var gotSince time.Time
	client, _ := dial(t, fakeCollector{collect: func(_ context.Context, repo string, s time.Time) ([]collector.Event, error) {
		gotRepo, gotSince = repo, s
		return []collector.Event{
			{Type: collector.EventTypePullRequest, ExternalID: "7", Title: "PR", Description: "corpo", Author: "ana",
				URL: "u", State: "merged", OccurredAt: occurred, SourceUpdatedAt: occurred.Add(time.Hour)},
		}, nil
	}})

	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()
	resp, err := client.CollectEvents(ctx, &collectorv1.CollectEventsRequest{
		Repository: "o/r",
		Since:      timestamppb.New(since),
	})
	if err != nil {
		t.Fatal(err)
	}
	if gotRepo != "o/r" || !gotSince.Equal(since) {
		t.Errorf("requisição mal convertida: repo=%q since=%s", gotRepo, gotSince)
	}
	if len(resp.GetEvents()) != 1 {
		t.Fatalf("esperava 1 evento, veio %d", len(resp.GetEvents()))
	}
	e := resp.GetEvents()[0]
	if e.GetType() != collectorv1.EventType_EVENT_TYPE_PULL_REQUEST || e.GetExternalId() != "7" ||
		e.GetState() != "merged" || e.GetDescription() != "corpo" || !e.GetOccurredAt().AsTime().Equal(occurred) {
		t.Errorf("evento mal convertido: %v", e)
	}
}

func TestCollectEventsWithoutSinceMeansZeroTime(t *testing.T) {
	var gotSince time.Time
	client, _ := dial(t, fakeCollector{collect: func(_ context.Context, _ string, s time.Time) ([]collector.Event, error) {
		gotSince = s
		return nil, nil
	}})
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()
	if _, err := client.CollectEvents(ctx, &collectorv1.CollectEventsRequest{Repository: "o/r"}); err != nil {
		t.Fatal(err)
	}
	if !gotSince.IsZero() {
		t.Errorf("since ausente deveria virar time.Time zero, veio %s", gotSince)
	}
}

func TestDomainErrorsBecomeStatusCodes(t *testing.T) {
	tests := []struct {
		err  error
		want codes.Code
	}{
		{fmt.Errorf("%w: x", collector.ErrInvalidRepository), codes.InvalidArgument},
		{fmt.Errorf("commits: %w", collector.ErrRepositoryNotFound), codes.NotFound},
		{fmt.Errorf("commits: %w", collector.ErrRateLimited), codes.ResourceExhausted},
		{fmt.Errorf("commits: %w", collector.ErrUpstream), codes.Unavailable},
		{context.DeadlineExceeded, codes.DeadlineExceeded},
		{errors.New("inesperado"), codes.Internal},
	}
	for _, tt := range tests {
		t.Run(tt.want.String(), func(t *testing.T) {
			client, _ := dial(t, fakeCollector{collect: func(context.Context, string, time.Time) ([]collector.Event, error) {
				return nil, tt.err
			}})
			ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
			defer cancel()
			_, err := client.CollectEvents(ctx, &collectorv1.CollectEventsRequest{Repository: "o/r"})
			if got := status.Code(err); got != tt.want {
				t.Errorf("esperava %s, veio %s (%v)", tt.want, got, err)
			}
		})
	}
}

func TestClientDeadlineIsPropagatedToTheCollector(t *testing.T) {
	client, _ := dial(t, fakeCollector{collect: func(ctx context.Context, _ string, _ time.Time) ([]collector.Event, error) {
		<-ctx.Done() // só termina quando o prazo do cliente chega ao servidor
		return nil, ctx.Err()
	}})

	ctx, cancel := context.WithTimeout(context.Background(), 50*time.Millisecond)
	defer cancel()
	start := time.Now()
	_, err := client.CollectEvents(ctx, &collectorv1.CollectEventsRequest{Repository: "o/r"})
	if status.Code(err) != codes.DeadlineExceeded {
		t.Fatalf("esperava DEADLINE_EXCEEDED, veio %v", err)
	}
	if time.Since(start) > time.Second {
		t.Errorf("o prazo não foi respeitado")
	}
}

func TestHealthIsServing(t *testing.T) {
	_, hc := dial(t, fakeCollector{})
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()
	resp, err := hc.Check(ctx, &healthpb.HealthCheckRequest{})
	if err != nil {
		t.Fatal(err)
	}
	if resp.GetStatus() != healthpb.HealthCheckResponse_SERVING {
		t.Errorf("esperava SERVING, veio %s", resp.GetStatus())
	}
}

func TestGetRepositoryConvertsResponseAndErrors(t *testing.T) {
	client, _ := dial(t, fakeCollector{describe: func(_ context.Context, repo string) (collector.Repository, error) {
		switch repo {
		case "o/missing":
			return collector.Repository{}, fmt.Errorf("repositório: %w", collector.ErrRepositoryNotFound)
		case "o/private":
			return collector.Repository{FullName: "o/private", HTMLURL: "u", Private: true}, nil
		default:
			return collector.Repository{FullName: "O/R", HTMLURL: "https://github.com/O/R", DefaultBranch: "main"}, nil
		}
	}})
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()

	resp, err := client.GetRepository(ctx, &collectorv1.GetRepositoryRequest{Repository: "o/r"})
	if err != nil {
		t.Fatal(err)
	}
	if resp.GetFullName() != "O/R" || resp.GetIsPrivate() || resp.GetDefaultBranch() != "main" {
		t.Errorf("resposta mal convertida: %v", resp)
	}

	private, err := client.GetRepository(ctx, &collectorv1.GetRepositoryRequest{Repository: "o/private"})
	if err != nil || !private.GetIsPrivate() {
		t.Errorf("repositório privado mal informado: %v %v", private, err)
	}

	_, err = client.GetRepository(ctx, &collectorv1.GetRepositoryRequest{Repository: "o/missing"})
	if status.Code(err) != codes.NotFound {
		t.Errorf("esperava NOT_FOUND, veio %v", err)
	}
}
