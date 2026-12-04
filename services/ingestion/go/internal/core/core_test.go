package core

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/joapedu/sentinel/services/ingestion/internal/github"
)

func TestClientSendsTokenAndDecodesResponses(t *testing.T) {
	mux := http.NewServeMux()
	mux.HandleFunc("/api/v1/ingestion/projects", func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("X-Ingestion-Token") != "seg" {
			http.Error(w, "no", http.StatusUnauthorized)
			return
		}
		w.Write([]byte(`[{"projectId":"p1","githubRepo":"o/r","lastSyncedAt":null}]`))
	})
	mux.HandleFunc("/api/v1/ingestion/projects/p1/events", func(w http.ResponseWriter, r *http.Request) {
		var body struct {
			Events []github.Event `json:"events"`
		}
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil || len(body.Events) != 1 {
			http.Error(w, "bad", http.StatusBadRequest)
			return
		}
		w.Write([]byte(`{"received":1,"created":1,"updated":0}`))
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()

	c := NewClient(srv.URL, "seg")
	targets, err := c.Targets(context.Background())
	if err != nil || len(targets) != 1 || targets[0].GitHubRepo != "o/r" || targets[0].LastSyncedAt != nil {
		t.Fatalf("targets inesperados: %+v err=%v", targets, err)
	}
	res, err := c.SendEvents(context.Background(), "p1", []github.Event{{Type: "ISSUE", ExternalID: "1", Title: "t", OccurredAt: time.Now()}})
	if err != nil || res.Created != 1 {
		t.Fatalf("resultado inesperado: %+v err=%v", res, err)
	}
	if _, err := NewClient(srv.URL, "errado").Targets(context.Background()); err == nil {
		t.Fatal("esperava erro com token inválido")
	}
}
