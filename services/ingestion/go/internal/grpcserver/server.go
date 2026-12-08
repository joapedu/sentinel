// Package grpcserver é o adaptador de entrada gRPC: converte as mensagens do
// contrato sentinel.collector.v1 para o domínio e os erros do domínio para
// códigos de status gRPC.
package grpcserver

import (
	"context"
	"errors"
	"log/slog"
	"time"

	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/status"
	"google.golang.org/protobuf/types/known/timestamppb"

	collectorv1 "github.com/joapedu/sentinel/services/ingestion/gen/sentinel/collector/v1"
	"github.com/joapedu/sentinel/services/ingestion/internal/collector"
)

// Collector é o caso de uso que o servidor expõe.
type Collector interface {
	Collect(ctx context.Context, repo string, since time.Time) ([]collector.Event, error)
	Describe(ctx context.Context, repo string) (collector.Repository, error)
}

// Server implementa collectorv1.GitHubCollectorServiceServer.
type Server struct {
	collectorv1.UnimplementedGitHubCollectorServiceServer
	collector Collector
	log       *slog.Logger
}

// New cria o servidor sobre o caso de uso de coleta.
func New(c Collector, log *slog.Logger) *Server {
	return &Server{collector: c, log: log}
}

// CollectEvents atende à RPC de mesmo nome.
func (s *Server) CollectEvents(
	ctx context.Context,
	req *collectorv1.CollectEventsRequest,
) (*collectorv1.CollectEventsResponse, error) {
	var since time.Time
	if req.GetSince() != nil {
		if err := req.GetSince().CheckValid(); err != nil {
			return nil, status.Errorf(codes.InvalidArgument, "since inválido: %v", err)
		}
		since = req.GetSince().AsTime()
	}

	start := time.Now()
	events, err := s.collector.Collect(ctx, req.GetRepository(), since)
	if err != nil {
		st := toStatus(err)
		s.log.WarnContext(ctx, "coleta falhou",
			"repo", req.GetRepository(), "code", st.Code().String(), "err", err)
		return nil, st.Err()
	}

	s.log.InfoContext(ctx, "coleta concluída",
		"repo", req.GetRepository(), "eventos", len(events), "duracao", time.Since(start).String())

	resp := &collectorv1.CollectEventsResponse{Events: make([]*collectorv1.Event, 0, len(events))}
	for _, e := range events {
		resp.Events = append(resp.Events, toProto(e))
	}
	return resp, nil
}

// GetRepository atende à RPC de mesmo nome.
func (s *Server) GetRepository(
	ctx context.Context,
	req *collectorv1.GetRepositoryRequest,
) (*collectorv1.GetRepositoryResponse, error) {
	r, err := s.collector.Describe(ctx, req.GetRepository())
	if err != nil {
		st := toStatus(err)
		s.log.WarnContext(ctx, "consulta de repositório falhou",
			"repo", req.GetRepository(), "code", st.Code().String(), "err", err)
		return nil, st.Err()
	}
	return &collectorv1.GetRepositoryResponse{
		FullName:      r.FullName,
		HtmlUrl:       r.HTMLURL,
		IsPrivate:     r.Private,
		DefaultBranch: r.DefaultBranch,
	}, nil
}

// toStatus traduz um erro do domínio (ou do contexto) para um status gRPC.
func toStatus(err error) *status.Status {
	switch {
	case errors.Is(err, collector.ErrInvalidRepository):
		return status.New(codes.InvalidArgument, err.Error())
	case errors.Is(err, collector.ErrRepositoryNotFound):
		return status.New(codes.NotFound, err.Error())
	case errors.Is(err, collector.ErrRateLimited):
		return status.New(codes.ResourceExhausted, err.Error())
	case errors.Is(err, collector.ErrUpstream):
		return status.New(codes.Unavailable, err.Error())
	case errors.Is(err, context.DeadlineExceeded):
		return status.New(codes.DeadlineExceeded, "prazo da coleta esgotado")
	case errors.Is(err, context.Canceled):
		return status.New(codes.Canceled, "coleta cancelada pelo cliente")
	default:
		return status.New(codes.Internal, "erro interno na coleta")
	}
}

func toProto(e collector.Event) *collectorv1.Event {
	return &collectorv1.Event{
		Type:            toProtoType(e.Type),
		ExternalId:      e.ExternalID,
		Title:           e.Title,
		Description:     e.Description,
		Author:          e.Author,
		Url:             e.URL,
		State:           e.State,
		OccurredAt:      timestamppb.New(e.OccurredAt),
		SourceUpdatedAt: timestamppb.New(e.SourceUpdatedAt),
	}
}

func toProtoType(t collector.EventType) collectorv1.EventType {
	switch t {
	case collector.EventTypeIssue:
		return collectorv1.EventType_EVENT_TYPE_ISSUE
	case collector.EventTypePullRequest:
		return collectorv1.EventType_EVENT_TYPE_PULL_REQUEST
	case collector.EventTypeCommit:
		return collectorv1.EventType_EVENT_TYPE_COMMIT
	default:
		return collectorv1.EventType_EVENT_TYPE_UNSPECIFIED
	}
}
