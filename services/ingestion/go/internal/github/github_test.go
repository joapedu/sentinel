package github

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/joapedu/sentinel/services/ingestion/internal/collector"
)

func TestNormalizesIssuesPullRequestsAndCommits(t *testing.T) {
	mux := http.NewServeMux()
	mux.HandleFunc("/repos/o/r/issues", func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("Authorization") != "Bearer tok" {
			t.Errorf("token do GitHub ausente")
		}
		if r.URL.Query().Get("since") != "2026-11-01T00:00:00Z" {
			t.Errorf("since inesperado: %s", r.URL.Query().Get("since"))
		}
		w.Write([]byte(`[
		 {"number":1,"title":"Issue","state":"open","html_url":"u1","user":{"login":"ana"},"created_at":"2026-11-02T10:00:00Z","updated_at":"2026-11-03T10:00:00Z"},
		 {"number":2,"title":"PR","state":"closed","html_url":"u2","user":{"login":"bia"},"created_at":"2026-11-02T11:00:00Z","updated_at":"2026-11-04T10:00:00Z","pull_request":{"merged_at":"2026-11-04T10:00:00Z"}}
		]`))
	})
	mux.HandleFunc("/repos/o/r/commits", func(w http.ResponseWriter, r *http.Request) {
		w.Write([]byte(`[{"sha":"abc","html_url":"u3","author":{"login":"caio"},
		 "commit":{"message":"feat: algo\n\ncorpo longo","author":{"name":"Caio","date":"2026-11-05T10:00:00Z"},"committer":{"date":"2026-11-05T10:01:00Z"}}}]`))
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()

	c := NewClient(srv.URL, "tok")
	since := time.Date(2026, 11, 1, 0, 0, 0, 0, time.UTC)

	issues, err := c.IssuesAndPullRequests(context.Background(), "o/r", since)
	if err != nil {
		t.Fatal(err)
	}
	if len(issues) != 2 {
		t.Fatalf("esperava 2 issues/PRs, veio %d", len(issues))
	}
	if issues[0].Type != collector.EventTypeIssue || issues[0].ExternalID != "1" || issues[0].Author != "ana" {
		t.Errorf("issue mal normalizada: %+v", issues[0])
	}
	if issues[1].Type != collector.EventTypePullRequest || issues[1].State != "merged" {
		t.Errorf("PR mal normalizado: %+v", issues[1])
	}

	commits, err := c.Commits(context.Background(), "o/r", since)
	if err != nil {
		t.Fatal(err)
	}
	if len(commits) != 1 {
		t.Fatalf("esperava 1 commit, veio %d", len(commits))
	}
	cm := commits[0]
	if cm.Type != collector.EventTypeCommit || cm.ExternalID != "abc" || cm.Title != "feat: algo" || cm.Author != "caio" {
		t.Errorf("commit mal normalizado: %+v", cm)
	}
	if !cm.SourceUpdatedAt.After(cm.OccurredAt) {
		t.Errorf("sourceUpdatedAt deveria ser a data do committer")
	}
}

func TestPaginates(t *testing.T) {
	pages := 0
	mux := http.NewServeMux()
	mux.HandleFunc("/repos/o/r/issues", func(w http.ResponseWriter, r *http.Request) {
		pages++
		if r.URL.Query().Get("page") == "1" {
			w.Write([]byte("["))
			for i := 0; i < perPage; i++ {
				if i > 0 {
					w.Write([]byte(","))
				}
				w.Write([]byte(`{"number":1,"title":"x","state":"open","created_at":"2026-11-02T10:00:00Z","updated_at":"2026-11-02T10:00:00Z"}`))
			}
			w.Write([]byte("]"))
			return
		}
		w.Write([]byte("[]"))
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()

	events, err := NewClient(srv.URL, "").IssuesAndPullRequests(context.Background(), "o/r", time.Now())
	if err != nil {
		t.Fatal(err)
	}
	if pages != 2 || len(events) != perPage {
		t.Errorf("paginação incorreta: páginas=%d eventos=%d", pages, len(events))
	}
}

func TestMapsHTTPStatusToDomainErrors(t *testing.T) {
	tests := []struct {
		name    string
		handler http.HandlerFunc
		want    error
	}{
		{"404 vira ErrRepositoryNotFound", func(w http.ResponseWriter, _ *http.Request) {
			http.Error(w, "Not Found", http.StatusNotFound)
		}, collector.ErrRepositoryNotFound},
		{"429 vira ErrRateLimited", func(w http.ResponseWriter, _ *http.Request) {
			w.WriteHeader(http.StatusTooManyRequests)
		}, collector.ErrRateLimited},
		{"403 sem cota vira ErrRateLimited", func(w http.ResponseWriter, _ *http.Request) {
			w.Header().Set("X-RateLimit-Remaining", "0")
			w.WriteHeader(http.StatusForbidden)
		}, collector.ErrRateLimited},
		{"500 vira ErrUpstream", func(w http.ResponseWriter, _ *http.Request) {
			http.Error(w, "boom", http.StatusInternalServerError)
		}, collector.ErrUpstream},
		{"JSON inválido vira ErrUpstream", func(w http.ResponseWriter, _ *http.Request) {
			w.Write([]byte("{nao-e-lista"))
		}, collector.ErrUpstream},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			srv := httptest.NewServer(tt.handler)
			defer srv.Close()
			_, err := NewClient(srv.URL, "").Commits(context.Background(), "o/r", time.Now())
			if !errors.Is(err, tt.want) {
				t.Errorf("esperava %v, veio %v", tt.want, err)
			}
		})
	}
}

func TestEmptyRepositoryIsNotAnError(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		w.WriteHeader(http.StatusConflict)
	}))
	defer srv.Close()

	events, err := NewClient(srv.URL, "").Commits(context.Background(), "o/r", time.Now())
	if err != nil || len(events) != 0 {
		t.Errorf("repositório vazio deveria devolver lista vazia, veio %v / %v", events, err)
	}
}

func TestStopsWhenContextIsDone(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		select {
		case <-r.Context().Done():
		case <-time.After(2 * time.Second):
		}
	}))
	defer srv.Close()

	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Millisecond)
	defer cancel()
	_, err := NewClient(srv.URL, "").Commits(ctx, "o/r", time.Now())
	if !errors.Is(err, context.DeadlineExceeded) {
		t.Errorf("esperava context.DeadlineExceeded, veio %v", err)
	}
}

func TestRepositoryAndDescriptions(t *testing.T) {
	mux := http.NewServeMux()
	mux.HandleFunc("/repos/o/r", func(w http.ResponseWriter, _ *http.Request) {
		w.Write([]byte(`{"full_name":"O/R","html_url":"https://github.com/O/R","private":true,"default_branch":"main"}`))
	})
	mux.HandleFunc("/repos/o/missing", func(w http.ResponseWriter, _ *http.Request) {
		http.Error(w, "Not Found", http.StatusNotFound)
	})
	mux.HandleFunc("/repos/o/r/issues", func(w http.ResponseWriter, _ *http.Request) {
		w.Write([]byte(`[{"number":1,"title":"t","body":"  corpo da issue  ","state":"open","created_at":"2026-11-02T10:00:00Z","updated_at":"2026-11-02T10:00:00Z"}]`))
	})
	mux.HandleFunc("/repos/o/r/commits", func(w http.ResponseWriter, _ *http.Request) {
		w.Write([]byte(`[{"sha":"abc","commit":{"message":"feat: x\n\nporque sim","author":{"name":"A","date":"2026-11-05T10:00:00Z"},"committer":{"date":"2026-11-05T10:00:00Z"}}}]`))
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()
	c := NewClient(srv.URL, "")

	repo, err := c.Repository(context.Background(), "o/r")
	if err != nil || repo.FullName != "O/R" || !repo.Private || repo.DefaultBranch != "main" {
		t.Errorf("repositório mal lido: %+v %v", repo, err)
	}
	if _, err := c.Repository(context.Background(), "o/missing"); !errors.Is(err, collector.ErrRepositoryNotFound) {
		t.Errorf("esperava ErrRepositoryNotFound, veio %v", err)
	}

	issues, err := c.IssuesAndPullRequests(context.Background(), "o/r", time.Now())
	if err != nil || len(issues) != 1 || issues[0].Description != "corpo da issue" {
		t.Errorf("descrição da issue: %+v %v", issues, err)
	}
	commits, err := c.Commits(context.Background(), "o/r", time.Now())
	if err != nil || len(commits) != 1 || commits[0].Title != "feat: x" || commits[0].Description != "porque sim" {
		t.Errorf("descrição do commit: %+v %v", commits, err)
	}
}
