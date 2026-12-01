// Package github consulta a API REST do GitHub e normaliza issues, pull requests e commits.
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
)

// Event é o evento normalizado enviado ao serviço principal.
type Event struct {
	Type            string    `json:"type"`
	ExternalID      string    `json:"externalId"`
	Title           string    `json:"title"`
	Author          string    `json:"author,omitempty"`
	URL             string    `json:"url,omitempty"`
	State           string    `json:"state,omitempty"`
	OccurredAt      time.Time `json:"occurredAt"`
	SourceUpdatedAt time.Time `json:"sourceUpdatedAt"`
}

const (
	TypeIssue       = "ISSUE"
	TypePullRequest = "PULL_REQUEST"
	TypeCommit      = "COMMIT"

	perPage  = 100
	maxPages = 20
)

// Client é um cliente mínimo da API do GitHub.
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

// Fetch coleta issues, pull requests e commits do repositório (owner/repo) alterados desde `since`.
func (c *Client) Fetch(ctx context.Context, repo string, since time.Time) ([]Event, error) {
	issues, err := c.issuesAndPulls(ctx, repo, since)
	if err != nil {
		return nil, fmt.Errorf("issues e pull requests: %w", err)
	}
	commits, err := c.commits(ctx, repo, since)
	if err != nil {
		return nil, fmt.Errorf("commits: %w", err)
	}
	return append(issues, commits...), nil
}

type ghUser struct {
	Login string `json:"login"`
}

type ghIssue struct {
	Number      int       `json:"number"`
	Title       string    `json:"title"`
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

func (c *Client) issuesAndPulls(ctx context.Context, repo string, since time.Time) ([]Event, error) {
	var events []Event
	for page := 1; page <= maxPages; page++ {
		q := url.Values{
			"state":     {"all"},
			"sort":      {"updated"},
			"direction": {"asc"},
			"since":     {since.UTC().Format(time.RFC3339)},
			"per_page":  {fmt.Sprint(perPage)},
			"page":      {fmt.Sprint(page)},
		}
		var items []ghIssue
		if err := c.get(ctx, fmt.Sprintf("/repos/%s/issues", repo), q, &items); err != nil {
			return nil, err
		}
		for _, it := range items {
			events = append(events, normalizeIssue(it))
		}
		if len(items) < perPage {
			break
		}
	}
	return events, nil
}

func (c *Client) commits(ctx context.Context, repo string, since time.Time) ([]Event, error) {
	var events []Event
	for page := 1; page <= maxPages; page++ {
		q := url.Values{
			"since":    {since.UTC().Format(time.RFC3339)},
			"per_page": {fmt.Sprint(perPage)},
			"page":     {fmt.Sprint(page)},
		}
		var items []ghCommit
		if err := c.get(ctx, fmt.Sprintf("/repos/%s/commits", repo), q, &items); err != nil {
			return nil, err
		}
		for _, it := range items {
			events = append(events, normalizeCommit(it))
		}
		if len(items) < perPage {
			break
		}
	}
	return events, nil
}

func normalizeIssue(it ghIssue) Event {
	e := Event{
		Type:            TypeIssue,
		ExternalID:      fmt.Sprint(it.Number),
		Title:           it.Title,
		Author:          it.User.Login,
		URL:             it.HTMLURL,
		State:           it.State,
		OccurredAt:      it.CreatedAt,
		SourceUpdatedAt: it.UpdatedAt,
	}
	if it.PullRequest != nil {
		e.Type = TypePullRequest
		if it.PullRequest.MergedAt != nil {
			e.State = "merged"
		}
	}
	return e
}

func normalizeCommit(it ghCommit) Event {
	author := it.Commit.Author.Name
	if it.Author != nil && it.Author.Login != "" {
		author = it.Author.Login
	}
	title, _, _ := strings.Cut(strings.TrimSpace(it.Commit.Message), "\n")
	if len(title) > 500 {
		title = title[:500]
	}
	date := it.Commit.Author.Date
	updated := it.Commit.Committer.Date
	if updated.IsZero() {
		updated = date
	}
	return Event{
		Type:            TypeCommit,
		ExternalID:      it.SHA,
		Title:           title,
		Author:          author,
		URL:             it.HTMLURL,
		OccurredAt:      date,
		SourceUpdatedAt: updated,
	}
}

func (c *Client) get(ctx context.Context, path string, q url.Values, out any) error {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, c.BaseURL+path+"?"+q.Encode(), nil)
	if err != nil {
		return err
	}
	req.Header.Set("Accept", "application/vnd.github+json")
	req.Header.Set("X-GitHub-Api-Version", "2022-11-28")
	if c.Token != "" {
		req.Header.Set("Authorization", "Bearer "+c.Token)
	}
	resp, err := c.HTTP.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusConflict { // repositório vazio (sem commits)
		return nil
	}
	if resp.StatusCode != http.StatusOK {
		body, _ := io.ReadAll(io.LimitReader(resp.Body, 512))
		return fmt.Errorf("GitHub respondeu %d: %s", resp.StatusCode, strings.TrimSpace(string(body)))
	}
	return json.NewDecoder(resp.Body).Decode(out)
}
