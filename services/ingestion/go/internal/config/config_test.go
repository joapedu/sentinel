package config

import (
	"testing"
	"time"
)

func TestLoadAppliesDefaults(t *testing.T) {
	t.Setenv("GRPC_ADDR", "")
	t.Setenv("GITHUB_API_URL", "")
	t.Setenv("SHUTDOWN_TIMEOUT", "")

	cfg, err := Load()
	if err != nil {
		t.Fatal(err)
	}
	if cfg.GRPCAddr != ":9090" || cfg.GitHubAPIURL != "https://api.github.com" || cfg.ShutdownTimeout != 10*time.Second {
		t.Errorf("defaults inesperados: %+v", cfg)
	}
}

func TestLoadReadsEnvironment(t *testing.T) {
	t.Setenv("GRPC_ADDR", ":7000")
	t.Setenv("GITHUB_TOKEN", "tok")
	t.Setenv("SHUTDOWN_TIMEOUT", "3s")

	cfg, err := Load()
	if err != nil {
		t.Fatal(err)
	}
	if cfg.GRPCAddr != ":7000" || cfg.GitHubToken != "tok" || cfg.ShutdownTimeout != 3*time.Second {
		t.Errorf("configuração não lida do ambiente: %+v", cfg)
	}
}

func TestLoadRejectsInvalidDuration(t *testing.T) {
	for _, v := range []string{"abc", "-1s", "0s"} {
		t.Setenv("SHUTDOWN_TIMEOUT", v)
		if _, err := Load(); err == nil {
			t.Errorf("esperava erro para SHUTDOWN_TIMEOUT=%q", v)
		}
	}
}
