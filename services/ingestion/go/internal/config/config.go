// Package config lê a configuração do serviço a partir de variáveis de ambiente.
package config

import (
	"fmt"
	"os"
	"time"
)

// Config reúne os parâmetros de execução do serviço coletor.
type Config struct {
	// GRPCAddr é o endereço em que o servidor gRPC escuta (ex.: ":9090").
	GRPCAddr string
	// GitHubToken é opcional; eleva o limite de 60 para 5000 requisições/hora.
	GitHubToken  string
	GitHubAPIURL string
	// ShutdownTimeout limita a espera pelas chamadas em andamento no encerramento.
	ShutdownTimeout time.Duration
}

// Load monta a configuração; falha se algum valor for inválido.
func Load() (Config, error) {
	cfg := Config{
		GRPCAddr:     getenv("GRPC_ADDR", ":9090"),
		GitHubToken:  os.Getenv("GITHUB_TOKEN"),
		GitHubAPIURL: getenv("GITHUB_API_URL", "https://api.github.com"),
	}
	var err error
	if cfg.ShutdownTimeout, err = duration("SHUTDOWN_TIMEOUT", 10*time.Second); err != nil {
		return Config{}, err
	}
	return cfg, nil
}

func getenv(key, fallback string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return fallback
}

func duration(key string, fallback time.Duration) (time.Duration, error) {
	v := os.Getenv(key)
	if v == "" {
		return fallback, nil
	}
	d, err := time.ParseDuration(v)
	if err != nil || d <= 0 {
		return 0, fmt.Errorf("%s inválido: %q", key, v)
	}
	return d, nil
}
