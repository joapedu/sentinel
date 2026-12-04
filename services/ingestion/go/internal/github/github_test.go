package github

import (
	"context"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func TestFetchNormalizesIssuesPullRequestsAndCommits(t *testing.T) {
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

	since := time.Date(2026, 11, 1, 0, 0, 0, 0, time.UTC)
	events, err := NewClient(srv.URL, "tok").Fetch(context.Background(), "o/r", since)
	if err != nil {
		t.Fatal(err)
	}
	if len(events) != 3 {
		t.Fatalf("esperava 3 eventos, veio %d", len(events))
	}
	if events[0].Type != TypeIssue || events[0].ExternalID != "1" || events[0].Author != "ana" {
		t.Errorf("issue mal normalizada: %+v", events[0])
	}
	if events[1].Type != TypePullRequest || events[1].State != "merged" {
		t.Errorf("PR mal normalizado: %+v", events[1])
	}
	if events[2].Type != TypeCommit || events[2].ExternalID != "abc" || events[2].Title != "feat: algo" || events[2].Author != "caio" {
		t.Errorf("commit mal normalizado: %+v", events[2])
	}
	if !events[2].SourceUpdatedAt.After(events[2].OccurredAt) {
		t.Errorf("sourceUpdatedAt deveria ser a data do committer")
	}
}

func TestFetchPaginates(t *testing.T) {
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
	mux.HandleFunc("/repos/o/r/commits", func(w http.ResponseWriter, r *http.Request) { w.Write([]byte("[]")) })
	srv := httptest.NewServer(mux)
	defer srv.Close()

	events, err := NewClient(srv.URL, "").Fetch(context.Background(), "o/r", time.Now())
	if err != nil {
		t.Fatal(err)
	}
	if pages != 2 || len(events) != perPage {
		t.Errorf("paginação incorreta: páginas=%d eventos=%d", pages, len(events))
	}
}

func TestFetchReportsHTTPErrorAndEmptyRepo(t *testing.T) {
	mux := http.NewServeMux()
	mux.HandleFunc("/repos/o/r/issues", func(w http.ResponseWriter, r *http.Request) { w.Write([]byte("[]")) })
	mux.HandleFunc("/repos/o/r/commits", func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusConflict) // repositório vazio
	})
	mux.HandleFunc("/repos/o/x/issues", func(w http.ResponseWriter, r *http.Request) {
		http.Error(w, "limite", http.StatusForbidden)
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()

	c := NewClient(srv.URL, "")
	if _, err := c.Fetch(context.Background(), "o/r", time.Now()); err != nil {
		t.Errorf("repositório vazio não deveria falhar: %v", err)
	}
	if _, err := c.Fetch(context.Background(), "o/x", time.Now()); err == nil {
		t.Errorf("esperava erro para 403")
	}
}
