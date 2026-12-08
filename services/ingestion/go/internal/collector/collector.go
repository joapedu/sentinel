// Package collector é o domínio do serviço: os eventos normalizados, os erros
// com nome e a coleta concorrente de uma fonte externa. Não conhece gRPC nem HTTP.
package collector

import (
	"context"
	"errors"
	"fmt"
	"regexp"
	"sort"
	"time"
)

// EventType classifica um evento coletado.
type EventType int

// Tipos de evento conhecidos.
const (
	EventTypeUnknown EventType = iota
	EventTypeIssue
	EventTypePullRequest
	EventTypeCommit
)

// Event é um acontecimento do repositório já normalizado.
type Event struct {
	Type            EventType
	ExternalID      string
	Title           string
	Description     string
	Author          string
	URL             string
	State           string
	OccurredAt      time.Time
	SourceUpdatedAt time.Time
}

// Repository descreve um repositório como a fonte o informa.
type Repository struct {
	FullName      string
	HTMLURL       string
	Private       bool
	DefaultBranch string
}

// Erros do domínio. Os adaptadores os embrulham com %w para acrescentar contexto;
// quem chama os identifica com errors.Is.
var (
	ErrInvalidRepository  = errors.New("repositório inválido")
	ErrRepositoryNotFound = errors.New("repositório não encontrado")
	ErrRateLimited        = errors.New("limite de requisições da fonte excedido")
	ErrUpstream           = errors.New("falha na fonte externa")
)

// Source é a fonte de eventos de que o coletor precisa. Declarada aqui, por quem a usa.
type Source interface {
	IssuesAndPullRequests(ctx context.Context, repo string, since time.Time) ([]Event, error)
	Commits(ctx context.Context, repo string, since time.Time) ([]Event, error)
	Repository(ctx context.Context, repo string) (Repository, error)
}

var repoPattern = regexp.MustCompile(`^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$`)

// Collector coleta os eventos de um repositório.
type Collector struct {
	source Source
}

// New cria um coletor sobre a fonte informada.
func New(source Source) *Collector {
	return &Collector{source: source}
}

// Describe valida o formato e consulta os dados do repositório na fonte.
func (c *Collector) Describe(ctx context.Context, repo string) (Repository, error) {
	if !repoPattern.MatchString(repo) {
		return Repository{}, fmt.Errorf("%w: %q (use o formato owner/repo)", ErrInvalidRepository, repo)
	}
	r, err := c.source.Repository(ctx, repo)
	if err != nil {
		return Repository{}, fmt.Errorf("repositório: %w", err)
	}
	return r, nil
}

type fetchResult struct {
	what   string
	events []Event
	err    error
}

// Collect busca, em paralelo, issues/pull requests e commits alterados desde `since`
// e devolve os eventos ordenados por data de ocorrência. A primeira falha cancela a
// outra busca; o prazo de ctx é respeitado mesmo que a fonte não o respeite.
func (c *Collector) Collect(ctx context.Context, repo string, since time.Time) ([]Event, error) {
	if !repoPattern.MatchString(repo) {
		return nil, fmt.Errorf("%w: %q (use o formato owner/repo)", ErrInvalidRepository, repo)
	}

	ctx, cancel := context.WithCancel(ctx)
	defer cancel()

	fetchers := []struct {
		what  string
		fetch func(context.Context, string, time.Time) ([]Event, error)
	}{
		{"issues e pull requests", c.source.IssuesAndPullRequests},
		{"commits", c.source.Commits},
	}

	// Canal com buffer: nenhuma goroutine fica presa se retornarmos antes de ler todas.
	results := make(chan fetchResult, len(fetchers))
	for _, f := range fetchers {
		go func() {
			events, err := f.fetch(ctx, repo, since)
			results <- fetchResult{what: f.what, events: events, err: err}
		}()
	}

	var all []Event
	for range fetchers {
		select {
		case <-ctx.Done():
			return nil, ctx.Err()
		case r := <-results:
			if r.err != nil {
				return nil, fmt.Errorf("%s: %w", r.what, r.err)
			}
			all = append(all, r.events...)
		}
	}

	sort.SliceStable(all, func(i, j int) bool { return all[i].OccurredAt.Before(all[j].OccurredAt) })
	return all, nil
}
