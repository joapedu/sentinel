// Comando ingestion: serviço de coleta de eventos do GitHub para o SENTINEL.
package main

import (
	"context"
	"log/slog"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/joapedu/sentinel/services/ingestion/internal/config"
	"github.com/joapedu/sentinel/services/ingestion/internal/core"
	"github.com/joapedu/sentinel/services/ingestion/internal/github"
	"github.com/joapedu/sentinel/services/ingestion/internal/syncer"
)

func main() {
	log := slog.New(slog.NewTextHandler(os.Stdout, nil))

	cfg, err := config.Load()
	if err != nil {
		log.Error("configuração inválida", "err", err)
		os.Exit(1)
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	s := &syncer.Syncer{
		Source:   github.NewClient(cfg.GitHubAPIURL, cfg.GitHubToken),
		Sink:     core.NewClient(cfg.CoreURL, cfg.IngestionToken),
		Lookback: cfg.Lookback,
		Log:      log,
		Now:      time.Now,
	}

	log.Info("serviço de ingestão iniciado", "core", cfg.CoreURL, "intervalo", cfg.PollInterval.String())
	s.Run(ctx, cfg.PollInterval)
	log.Info("serviço de ingestão encerrado")
}
