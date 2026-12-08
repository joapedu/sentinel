// Comando ingestion: servidor gRPC que coleta e normaliza eventos do GitHub
// para o serviço principal do SENTINEL.
//
// Uso:
//
//	ingestion              inicia o servidor
//	ingestion healthcheck  consulta o grpc.health.v1 local (usado pelo Docker)
package main

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net"
	"os"
	"os/signal"
	"syscall"
	"time"

	"google.golang.org/grpc"
	"google.golang.org/grpc/credentials/insecure"
	"google.golang.org/grpc/health"
	healthpb "google.golang.org/grpc/health/grpc_health_v1"
	"google.golang.org/grpc/reflection"

	collectorv1 "github.com/joapedu/sentinel/services/ingestion/gen/sentinel/collector/v1"
	"github.com/joapedu/sentinel/services/ingestion/internal/collector"
	"github.com/joapedu/sentinel/services/ingestion/internal/config"
	"github.com/joapedu/sentinel/services/ingestion/internal/github"
	"github.com/joapedu/sentinel/services/ingestion/internal/grpcserver"
)

func main() {
	log := slog.New(slog.NewTextHandler(os.Stdout, nil))

	cfg, err := config.Load()
	if err != nil {
		log.Error("configuração inválida", "err", err)
		os.Exit(1)
	}

	if len(os.Args) > 1 && os.Args[1] == "healthcheck" {
		if err := healthcheck(cfg.GRPCAddr); err != nil {
			fmt.Fprintln(os.Stderr, err)
			os.Exit(1)
		}
		return
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	if err := run(ctx, cfg, log); err != nil {
		log.Error("serviço encerrado com erro", "err", err)
		os.Exit(1)
	}
	log.Info("serviço encerrado")
}

func run(ctx context.Context, cfg config.Config, log *slog.Logger) error {
	lis, err := net.Listen("tcp", cfg.GRPCAddr)
	if err != nil {
		return fmt.Errorf("escutar em %s: %w", cfg.GRPCAddr, err)
	}

	srv := grpc.NewServer()
	coll := collector.New(github.NewClient(cfg.GitHubAPIURL, cfg.GitHubToken))
	collectorv1.RegisterGitHubCollectorServiceServer(srv, grpcserver.New(coll, log))

	healthSrv := health.NewServer()
	healthpb.RegisterHealthServer(srv, healthSrv)
	healthSrv.SetServingStatus(collectorv1.GitHubCollectorService_ServiceDesc.ServiceName, healthpb.HealthCheckResponse_SERVING)
	reflection.Register(srv)

	serveErr := make(chan error, 1)
	go func() { serveErr <- srv.Serve(lis) }()
	log.Info("servidor gRPC iniciado", "addr", cfg.GRPCAddr)

	select {
	case err := <-serveErr:
		return err
	case <-ctx.Done():
	}

	// Encerramento gracioso: deixa de aceitar chamadas, marca NOT_SERVING e espera
	// as chamadas em andamento até ShutdownTimeout; depois força o fim.
	log.Info("encerrando servidor gRPC", "timeout", cfg.ShutdownTimeout.String())
	healthSrv.Shutdown()
	done := make(chan struct{})
	go func() {
		srv.GracefulStop()
		close(done)
	}()
	select {
	case <-done:
	case <-time.After(cfg.ShutdownTimeout):
		log.Warn("prazo de encerramento esgotado; interrompendo chamadas em andamento")
		srv.Stop()
	}
	if err := <-serveErr; err != nil && !errors.Is(err, grpc.ErrServerStopped) {
		return err
	}
	return nil
}

func healthcheck(addr string) error {
	_, port, err := net.SplitHostPort(addr)
	if err != nil {
		return fmt.Errorf("GRPC_ADDR inválido: %w", err)
	}
	conn, err := grpc.NewClient("localhost:"+port, grpc.WithTransportCredentials(insecure.NewCredentials()))
	if err != nil {
		return err
	}
	defer conn.Close()

	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	resp, err := healthpb.NewHealthClient(conn).Check(ctx, &healthpb.HealthCheckRequest{})
	if err != nil {
		return fmt.Errorf("health check falhou: %w", err)
	}
	if resp.GetStatus() != healthpb.HealthCheckResponse_SERVING {
		return fmt.Errorf("serviço não está SERVING: %s", resp.GetStatus())
	}
	return nil
}
