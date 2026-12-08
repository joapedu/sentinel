# syntax=docker/dockerfile:1
# (docker build -f services/ingestion/go/Dockerfile .)

ARG GO_VERSION=1.24
ARG BUF_VERSION=1.50.0

FROM bufbuild/buf:${BUF_VERSION} AS buf

FROM golang:${GO_VERSION}-alpine AS generate
ENV PROTOC_GEN_GO_VERSION=v1.36.6 \
    PROTOC_GEN_GO_GRPC_VERSION=v1.5.1
COPY --from=buf /usr/local/bin/buf /usr/local/bin/buf
RUN --mount=type=cache,target=/root/go/pkg/mod \
    go install google.golang.org/protobuf/cmd/protoc-gen-go@${PROTOC_GEN_GO_VERSION} && \
    go install google.golang.org/grpc/cmd/protoc-gen-go-grpc@${PROTOC_GEN_GO_GRPC_VERSION}
WORKDIR /work
COPY buf.yaml buf.gen.yaml ./
COPY protos protos
RUN buf lint && buf generate

# isso aqui atualiza go.mod/go.sum só com Docker (rodar após mudar dependências):
#   docker build -f services/ingestion/go/Dockerfile --target gomod --output services/ingestion/go .
FROM golang:${GO_VERSION}-alpine AS modules
WORKDIR /src
COPY services/ingestion/go/ ./
COPY --from=generate /work/services/ingestion/go/gen ./gen
RUN go mod tidy

FROM scratch AS gomod
COPY --from=modules /src/go.mod /src/go.sum /

FROM golang:${GO_VERSION}-alpine AS build
WORKDIR /src
COPY services/ingestion/go/go.mod services/ingestion/go/go.sum ./
RUN --mount=type=cache,target=/go/pkg/mod go mod download
COPY services/ingestion/go/ ./
COPY --from=generate /work/services/ingestion/go/gen ./gen
RUN --mount=type=cache,target=/go/pkg/mod \
    CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /out/ingestion ./cmd/ingestion

# isso aqui para os testes só com Docker:
#   docker build -f services/ingestion/go/Dockerfile --target test .
FROM build AS test
RUN --mount=type=cache,target=/go/pkg/mod \
    test -z "$(gofmt -l $(find . -name '*.go' -not -path './gen/*'))" && \
    go vet ./... && \
    go test ./...

FROM alpine:3.20 AS runtime
RUN apk add --no-cache ca-certificates && adduser -D -u 10001 app
USER app
COPY --from=build /out/ingestion /usr/local/bin/ingestion
EXPOSE 9090
HEALTHCHECK --interval=10s --timeout=5s --start-period=5s --retries=5 CMD ["ingestion", "healthcheck"]
ENTRYPOINT ["ingestion"]
