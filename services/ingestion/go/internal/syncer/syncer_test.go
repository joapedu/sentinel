package syncer

import (
	"context"
	"errors"
	"io"
	"log/slog"
	"testing"
	"time"

	"github.com/joapedu/sentinel/services/ingestion/internal/core"
	"github.com/joapedu/sentinel/services/ingestion/internal/github"
)

type fakeSource struct {
	since  map[string]time.Time
	events map[string][]github.Event
	fail   map[string]bool
}

func (f *fakeSource) Fetch(_ context.Context, repo string, since time.Time) ([]github.Event, error) {
	f.since[repo] = since
	if f.fail[repo] {
		return nil, errors.New("boom")
	}
	return f.events[repo], nil
}

type fakeSink struct {
	targets []core.Target
	sent    map[string][]int
}

func (f *fakeSink) Targets(context.Context) ([]core.Target, error) { return f.targets, nil }

func (f *fakeSink) SendEvents(_ context.Context, id string, ev []github.Event) (core.Result, error) {
	f.sent[id] = append(f.sent[id], len(ev))
	return core.Result{Received: len(ev), Created: len(ev)}, nil
}

func TestRunOnceUsesCursorLookbackAndBatches(t *testing.T) {
	now := time.Date(2026, 11, 10, 0, 0, 0, 0, time.UTC)
	last := time.Date(2026, 11, 8, 0, 0, 0, 0, time.UTC)
	many := make([]github.Event, batchSize+1)

	src := &fakeSource{
		since:  map[string]time.Time{},
		events: map[string][]github.Event{"a/a": {{}, {}}, "b/b": many},
		fail:   map[string]bool{"c/c": true},
	}
	sink := &fakeSink{
		targets: []core.Target{
			{ProjectID: "1", GitHubRepo: "a/a"},
			{ProjectID: "2", GitHubRepo: "b/b", LastSyncedAt: &last},
			{ProjectID: "3", GitHubRepo: "c/c"},
		},
		sent: map[string][]int{},
	}
	s := &Syncer{Source: src, Sink: sink, Lookback: 24 * time.Hour,
		Log: slog.New(slog.NewTextHandler(io.Discard, nil)), Now: func() time.Time { return now }}

	if err := s.RunOnce(context.Background()); err != nil {
		t.Fatal(err)
	}
	if want := now.Add(-24 * time.Hour); !src.since["a/a"].Equal(want) {
		t.Errorf("primeira coleta deveria usar o lookback: %v", src.since["a/a"])
	}
	if !src.since["b/b"].Equal(last) {
		t.Errorf("coleta incremental deveria usar lastSyncedAt: %v", src.since["b/b"])
	}
	if got := sink.sent["2"]; len(got) != 2 || got[0] != batchSize || got[1] != 1 {
		t.Errorf("lotes incorretos: %v", got)
	}
	if _, ok := sink.sent["3"]; ok {
		t.Errorf("projeto com falha não deveria enviar eventos")
	}
	if len(sink.sent["1"]) != 1 {
		t.Errorf("falha em um projeto não pode impedir os demais")
	}
}
