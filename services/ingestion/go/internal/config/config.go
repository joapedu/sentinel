// Package config lê a configuração do serviço a partir de variáveis de ambiente.
package config

import (
	"errors"
	"fmt"
	"os"
	"time"
)

// Config reúne os parâmetros de execução do serviço de ingestão.
type Config struct {
	CoreURL        string
	IngestionToken string
	GitHubToken    string
	GitHubAPIURL   string
	PollInterval   time.Duration
	// Lookback é a janela usada na primeira coleta de um projeto sem eventos.
	Lookback time.Duration
}

// Load monta a configuração; falha se algo obrigatório estiver ausente.
func Load() (Config, error) {
	cfg := Config{
		CoreURL:        getenv("CORE_URL", "http://localhost:8080"),
		IngestionToken: os.Getenv("SENTINEL_INGESTION_TOKEN"),
		GitHubToken:    os.Getenv("GITHUB_TOKEN"),
		GitHubAPIURL:   getenv("GITHUB_API_URL", "https://api.github.com"),
	}
	if cfg.IngestionToken == "" {
		return Config{}, errors.New("SENTINEL_INGESTION_TOKEN é obrigatório")
	}

	var err error
	if cfg.PollInterval, err = duration("POLL_INTERVAL", 60*time.Second); err != nil {
		return Config{}, err
	}
	if cfg.Lookback, err = duration("INITIAL_LOOKBACK", 30*24*time.Hour); err != nil {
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
