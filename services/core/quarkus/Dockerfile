# syntax=docker/dockerfile:1
# Contexto de build: raiz do repositório (docker build -f services/core/quarkus/Dockerfile .).
# O layout /build/protos + /build/services/core/quarkus preserva o caminho relativo usado no
# pom.xml (${project.basedir}/../../../protos) para gerar os stubs gRPC.

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build/services/core/quarkus
COPY services/core/quarkus/pom.xml .
COPY services/core/quarkus/config config
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp dependency:go-offline
COPY protos src/main/proto
COPY services/core/quarkus/src src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 app
WORKDIR /app
COPY --from=build --chown=app /build/services/core/quarkus/target/quarkus-app/ ./
USER app
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=5s --start-period=40s --retries=10 \
    CMD curl -fsS http://localhost:8080/q/health/ready || exit 1
ENTRYPOINT ["java", "-jar", "quarkus-run.jar"]
