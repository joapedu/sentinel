package config

import (
	"testing"
	"time"
)

func TestLoadRequiresTokenAndAppliesDefaults(t *testing.T) {
	t.Setenv("SENTINEL_INGESTION_TOKEN", "")
	if _, err := Load(); err == nil {
		t.Fatal("esperava erro sem token")
	}

	t.Setenv("SENTINEL_INGESTION_TOKEN", "x")
	cfg, err := Load()
	if err != nil {
		t.Fatal(err)
	}
	if cfg.PollInterval != time.Minute || cfg.CoreURL != "http://localhost:8080" || cfg.GitHubAPIURL != "https://api.github.com" {
		t.Errorf("defaults inesperados: %+v", cfg)
	}

	t.Setenv("POLL_INTERVAL", "abc")
	if _, err := Load(); err == nil {
		t.Fatal("esperava erro para intervalo inválido")
	}
}
