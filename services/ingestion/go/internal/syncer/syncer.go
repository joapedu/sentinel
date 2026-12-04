// Package syncer orquestra o ciclo de coleta: GitHub -> normalização -> serviço principal.
package syncer

import (
	"context"
	"log/slog"
	"time"

	"github.com/joapedu/sentinel/services/ingestion/internal/core"
	"github.com/joapedu/sentinel/services/ingestion/internal/github"
)

const batchSize = 500

// Source coleta eventos de um repositório.
type Source interface {
	Fetch(ctx context.Context, repo string, since time.Time) ([]github.Event, error)
}

// Sink recebe os eventos normalizados.
type Sink interface {
	Targets(ctx context.Context) ([]core.Target, error)
	SendEvents(ctx context.Context, projectID string, events []github.Event) (core.Result, error)
}

// Syncer executa ciclos de coleta.
type Syncer struct {
	Source   Source
	Sink     Sink
	Lookback time.Duration
	Log      *slog.Logger
	Now      func() time.Time
}

// RunOnce coleta todos os projetos uma vez. Falhas em um projeto não impedem os demais.
func (s *Syncer) RunOnce(ctx context.Context) error {
	targets, err := s.Sink.Targets(ctx)
	if err != nil {
		return err
	}
	for _, t := range targets {
		if ctx.Err() != nil {
			return ctx.Err()
		}
		if err := s.syncTarget(ctx, t); err != nil {
			s.Log.Error("falha ao coletar projeto", "project", t.ProjectID, "repo", t.GitHubRepo, "err", err)
		}
	}
	return nil
}

func (s *Syncer) syncTarget(ctx context.Context, t core.Target) error {
	since := s.Now().Add(-s.Lookback)
	if t.LastSyncedAt != nil {
		since = *t.LastSyncedAt
	}
	events, err := s.Source.Fetch(ctx, t.GitHubRepo, since)
	if err != nil {
		return err
	}
	var created, updated int
	for start := 0; start < len(events); start += batchSize {
		end := min(start+batchSize, len(events))
		res, err := s.Sink.SendEvents(ctx, t.ProjectID, events[start:end])
		if err != nil {
			return err
		}
		created += res.Created
		updated += res.Updated
	}
	s.Log.Info("coleta concluída", "repo", t.GitHubRepo, "since", since.Format(time.RFC3339),
		"coletados", len(events), "criados", created, "atualizados", updated)
	return nil
}

// Run repete RunOnce a cada intervalo até o contexto ser cancelado.
func (s *Syncer) Run(ctx context.Context, interval time.Duration) {
	for {
		if err := s.RunOnce(ctx); err != nil && ctx.Err() == nil {
			s.Log.Error("falha no ciclo de coleta", "err", err)
		}
		select {
		case <-ctx.Done():
			return
		case <-time.After(interval):
		}
	}
}
