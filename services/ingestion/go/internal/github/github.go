// Package github é o adaptador HTTP da API REST do GitHub. Implementa
// collector.Source: consulta issues, pull requests e commits, normaliza-os e
// traduz as respostas de erro do GitHub para os erros do domínio.
package github

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strings"
	"time"

	"github.com/joapedu/sentinel/services/ingestion/internal/collector"
)

const (
	perPage  = 100
	maxPages = 20
)

// Client é um cliente mínimo da API do GitHub.
type Client struct {
	baseURL string
	token   string
	http    *http.Client
}

// NewClient cria um cliente. O prazo de cada chamada vem do contexto; o timeout
// do http.Client é só uma proteção para requisições individuais.
func NewClient(baseURL, token string) *Client {
	return &Client{
		baseURL: strings.TrimRight(baseURL, "/"),
		token:   token,
		http:    &http.Client{Timeout: 30 * time.Second},
	}
}

var _ collector.Source = (*Client)(nil)

type ghUser struct {
	Login string `json:"login"`
}

type ghRepository struct {
	FullName      string `json:"full_name"`
	HTMLURL       string `json:"html_url"`
	Private       bool   `json:"private"`
	DefaultBranch string `json:"default_branch"`
}

type ghIssue struct {
	Number      int       `json:"number"`
	Title       string    `json:"title"`
	Body        *string   `json:"body"`
	State       string    `json:"state"`
	HTMLURL     string    `json:"html_url"`
	User        ghUser    `json:"user"`
	CreatedAt   time.Time `json:"created_at"`
	UpdatedAt   time.Time `json:"updated_at"`
	PullRequest *struct {
		MergedAt *time.Time `json:"merged_at"`
	} `json:"pull_request"`
}

type ghCommit struct {
	SHA     string  `json:"sha"`
	HTMLURL string  `json:"html_url"`
	Author  *ghUser `json:"author"`
	Commit  struct {
		Message string `json:"message"`
		Author  struct {
			Name string    `json:"name"`
			Date time.Time `json:"date"`
		} `json:"author"`
		Committer struct {
			Date time.Time `json:"date"`
		} `json:"committer"`
	} `json:"commit"`
}

// IssuesAndPullRequests coleta issues e pull requests (o GitHub devolve os dois no
// mesmo endpoint) atualizados desde `since`.
func (c *Client) IssuesAndPullRequests(ctx context.Context, repo string, since time.Time) ([]collector.Event, error) {
	q := url.Values{
		"state":     {"all"},
		"sort":      {"updated"},
		"direction": {"asc"},
	}
	return paginate(ctx, c, "/repos/"+repo+"/issues", q, since, normalizeIssue)
}

// Repository consulta os dados do repositório (existência, visibilidade e URL).
func (c *Client) Repository(ctx context.Context, repo string) (collector.Repository, error) {
	var out ghRepository
	if err := c.get(ctx, "/repos/"+repo, url.Values{}, &out); err != nil {
		return collector.Repository{}, err
	}
	return collector.Repository{
		FullName:      out.FullName,
		HTMLURL:       out.HTMLURL,
		Private:       out.Private,
		DefaultBranch: out.DefaultBranch,
	}, nil
}

// Commits coleta os commits da branch padrão desde `since`.
func (c *Client) Commits(ctx context.Context, repo string, since time.Time) ([]collector.Event, error) {
	return paginate(ctx, c, "/repos/"+repo+"/commits", url.Values{}, since, normalizeCommit)
}

func paginate[T any](
	ctx context.Context,
	c *Client,
	path string,
	q url.Values,
	since time.Time,
	normalize func(T) collector.Event,
) ([]collector.Event, error) {
	if !since.IsZero() {
		q.Set("since", since.UTC().Format(time.RFC3339))
	}
	q.Set("per_page", fmt.Sprint(perPage))

	var events []collector.Event
	for page := 1; page <= maxPages; page++ {
		// Não começa uma nova página se o prazo já acabou.
		select {
		case <-ctx.Done():
			return nil, ctx.Err()
		default:
		}

		q.Set("page", fmt.Sprint(page))
		var items []T
		if err := c.get(ctx, path, q, &items); err != nil {
			return nil, err
		}
		for _, it := range items {
			events = append(events, normalize(it))
		}
		if len(items) < perPage {
			break
		}
	}
	return events, nil
}

func normalizeIssue(it ghIssue) collector.Event {
	e := collector.Event{
		Type:            collector.EventTypeIssue,
		ExternalID:      fmt.Sprint(it.Number),
		Title:           it.Title,
		Description:     strings.TrimSpace(deref(it.Body)),
		Author:          it.User.Login,
		URL:             it.HTMLURL,
		State:           it.State,
		OccurredAt:      it.CreatedAt,
		SourceUpdatedAt: it.UpdatedAt,
	}
	if it.PullRequest != nil {
		e.Type = collector.EventTypePullRequest
		if it.PullRequest.MergedAt != nil {
			e.State = "merged"
		}
	}
	return e
}

func normalizeCommit(it ghCommit) collector.Event {
	author := it.Commit.Author.Name
	if it.Author != nil && it.Author.Login != "" {
		author = it.Author.Login
	}
	title, body, _ := strings.Cut(strings.TrimSpace(it.Commit.Message), "\n")
	if len(title) > 500 {
		title = title[:500]
	}
	date := it.Commit.Author.Date
	updated := it.Commit.Committer.Date
	if updated.IsZero() {
		updated = date
	}
	return collector.Event{
		Type:            collector.EventTypeCommit,
		ExternalID:      it.SHA,
		Title:           title,
		Description:     strings.TrimSpace(body),
		Author:          author,
		URL:             it.HTMLURL,
		OccurredAt:      date,
		SourceUpdatedAt: updated,
	}
}

func deref(s *string) string {
	if s == nil {
		return ""
	}
	return *s
}

func (c *Client) get(ctx context.Context, path string, q url.Values, out any) error {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, c.baseURL+path+"?"+q.Encode(), nil)
	if err != nil {
		return fmt.Errorf("montar requisição %s: %w", path, err)
	}
	req.Header.Set("Accept", "application/vnd.github+json")
	req.Header.Set("X-GitHub-Api-Version", "2022-11-28")
	if c.token != "" {
		req.Header.Set("Authorization", "Bearer "+c.token)
	}

	resp, err := c.http.Do(req)
	if err != nil {
		// Prazo ou cancelamento do chamador têm precedência sobre o erro de rede.
		if ctxErr := ctx.Err(); ctxErr != nil {
			return ctxErr
		}
		return fmt.Errorf("%w: %v", collector.ErrUpstream, err)
	}
	defer resp.Body.Close()

	if err := statusError(resp); err != nil {
		return fmt.Errorf("GET %s: %w", path, err)
	}
	if resp.StatusCode == http.StatusConflict { // repositório vazio (sem commits)
		return nil
	}
	if err := json.NewDecoder(resp.Body).Decode(out); err != nil {
		return fmt.Errorf("%w: resposta inválida em %s: %v", collector.ErrUpstream, path, err)
	}
	return nil
}

// statusError traduz o status HTTP do GitHub para um erro do domínio (nil se ok).
func statusError(resp *http.Response) error {
	switch {
	case resp.StatusCode == http.StatusOK, resp.StatusCode == http.StatusConflict:
		return nil
	case resp.StatusCode == http.StatusNotFound:
		return collector.ErrRepositoryNotFound
	case resp.StatusCode == http.StatusTooManyRequests,
		resp.StatusCode == http.StatusForbidden && resp.Header.Get("X-RateLimit-Remaining") == "0":
		return collector.ErrRateLimited
	default:
		body, _ := io.ReadAll(io.LimitReader(resp.Body, 512))
		return fmt.Errorf("%w: GitHub respondeu %d: %s",
			collector.ErrUpstream, resp.StatusCode, strings.TrimSpace(string(body)))
	}
}
