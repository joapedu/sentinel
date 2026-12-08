package collector

import (
	"context"
	"errors"
	"sync/atomic"
	"testing"
	"time"
)

type fakeSource struct {
	issues      func(ctx context.Context) ([]Event, error)
	commits     func(ctx context.Context) ([]Event, error)
	gotRepo     atomic.Value
	issuesCalls atomic.Int32
}

func (f *fakeSource) IssuesAndPullRequests(ctx context.Context, repo string, _ time.Time) ([]Event, error) {
	f.gotRepo.Store(repo)
	f.issuesCalls.Add(1)
	return f.issues(ctx)
}

func (f *fakeSource) Commits(ctx context.Context, _ string, _ time.Time) ([]Event, error) {
	return f.commits(ctx)
}

func at(day int) time.Time { return time.Date(2026, 11, day, 0, 0, 0, 0, time.UTC) }

func TestCollectMergesBothSourcesSortedByOccurrence(t *testing.T) {
	src := &fakeSource{
		issues: func(context.Context) ([]Event, error) {
			return []Event{{Type: EventTypeIssue, ExternalID: "1", OccurredAt: at(3)}}, nil
		},
		commits: func(context.Context) ([]Event, error) {
			return []Event{{Type: EventTypeCommit, ExternalID: "abc", OccurredAt: at(1)}}, nil
		},
	}

	events, err := New(src).Collect(context.Background(), "o/r", at(1))
	if err != nil {
		t.Fatal(err)
	}
	if len(events) != 2 || events[0].ExternalID != "abc" || events[1].ExternalID != "1" {
		t.Fatalf("eventos fora de ordem ou incompletos: %+v", events)
	}
	if src.gotRepo.Load() != "o/r" {
		t.Errorf("repositório repassado incorreto: %v", src.gotRepo.Load())
	}
}

func TestCollectRejectsInvalidRepositoryWithoutCallingSource(t *testing.T) {
	src := &fakeSource{}
	for _, repo := range []string{"", "semBarra", "a/b/c", "o/ r"} {
		_, err := New(src).Collect(context.Background(), repo, at(1))
		if !errors.Is(err, ErrInvalidRepository) {
			t.Errorf("repo %q: esperava ErrInvalidRepository, veio %v", repo, err)
		}
	}
	if src.issuesCalls.Load() != 0 {
		t.Errorf("a fonte não deveria ser chamada para repositório inválido")
	}
}

func TestCollectFailureCancelsTheOtherFetch(t *testing.T) {
	cancelled := make(chan struct{})
	src := &fakeSource{
		issues: func(context.Context) ([]Event, error) {
			return nil, ErrRepositoryNotFound
		},
		commits: func(ctx context.Context) ([]Event, error) {
			<-ctx.Done()
			close(cancelled)
			return nil, ctx.Err()
		},
	}

	_, err := New(src).Collect(context.Background(), "o/r", at(1))
	if !errors.Is(err, ErrRepositoryNotFound) {
		t.Fatalf("esperava ErrRepositoryNotFound embrulhado, veio %v", err)
	}
	select {
	case <-cancelled:
	case <-time.After(time.Second):
		t.Fatal("a busca de commits não foi cancelada")
	}
}

func TestCollectRespectsDeadlineEvenIfSourceIgnoresIt(t *testing.T) {
	release := make(chan struct{})
	defer close(release)
	src := &fakeSource{
		// Fonte que ignora o contexto: só retorna quando o teste terminar.
		issues:  func(context.Context) ([]Event, error) { <-release; return nil, nil },
		commits: func(context.Context) ([]Event, error) { return nil, nil },
	}

	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Millisecond)
	defer cancel()

	start := time.Now()
	_, err := New(src).Collect(ctx, "o/r", at(1))
	if !errors.Is(err, context.DeadlineExceeded) {
		t.Fatalf("esperava context.DeadlineExceeded, veio %v", err)
	}
	if elapsed := time.Since(start); elapsed > 500*time.Millisecond {
		t.Errorf("o prazo não foi respeitado: levou %s", elapsed)
	}
}
