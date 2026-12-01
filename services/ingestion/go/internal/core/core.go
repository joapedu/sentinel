// Package core é o cliente da API de ingestão do serviço principal (Quarkus).
package core

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"strings"
	"time"

	"github.com/joapedu/sentinel/services/ingestion/internal/github"
)

// Target é um projeto com repositório GitHub a ser coletado.
type Target struct {
	ProjectID    string     `json:"projectId"`
	GitHubRepo   string     `json:"githubRepo"`
	LastSyncedAt *time.Time `json:"lastSyncedAt"`
}

// Result é o resultado de um lote enviado.
type Result struct {
	Received int `json:"received"`
	Created  int `json:"created"`
	Updated  int `json:"updated"`
}

// Client fala com o serviço principal usando o token de ingestão.
type Client struct {
	BaseURL string
	Token   string
	HTTP    *http.Client
}

// NewClient cria um cliente com timeout padrão.
func NewClient(baseURL, token string) *Client {
	return &Client{
		BaseURL: strings.TrimRight(baseURL, "/"),
		Token:   token,
		HTTP:    &http.Client{Timeout: 30 * time.Second},
	}
}

// Targets lista os projetos a coletar.
func (c *Client) Targets(ctx context.Context) ([]Target, error) {
	var out []Target
	if err := c.do(ctx, http.MethodGet, "/api/v1/ingestion/projects", nil, &out); err != nil {
		return nil, err
	}
	return out, nil
}

// SendEvents envia um lote de eventos (idempotente no servidor).
func (c *Client) SendEvents(ctx context.Context, projectID string, events []github.Event) (Result, error) {
	var res Result
	body := map[string]any{"events": events}
	err := c.do(ctx, http.MethodPost, "/api/v1/ingestion/projects/"+projectID+"/events", body, &res)
	return res, err
}

func (c *Client) do(ctx context.Context, method, path string, in, out any) error {
	var reader io.Reader
	if in != nil {
		b, err := json.Marshal(in)
		if err != nil {
			return err
		}
		reader = bytes.NewReader(b)
	}
	req, err := http.NewRequestWithContext(ctx, method, c.BaseURL+path, reader)
	if err != nil {
		return err
	}
	req.Header.Set("X-Ingestion-Token", c.Token)
	req.Header.Set("Accept", "application/json")
	if in != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	resp, err := c.HTTP.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		b, _ := io.ReadAll(io.LimitReader(resp.Body, 512))
		return fmt.Errorf("core respondeu %d em %s: %s", resp.StatusCode, path, strings.TrimSpace(string(b)))
	}
	return json.NewDecoder(resp.Body).Decode(out)
}
