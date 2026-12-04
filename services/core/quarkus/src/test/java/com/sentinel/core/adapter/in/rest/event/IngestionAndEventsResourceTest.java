package com.sentinel.core.adapter.in.rest.event;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;

import com.sentinel.core.adapter.out.persistence.repository.PanacheProjectRepository;
import com.sentinel.core.auth.User;
import com.sentinel.core.domain.project.Project;
import io.quarkus.elytron.security.common.BcryptUtil;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.smallrye.jwt.build.Jwt;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
class IngestionAndEventsResourceTest {

    private static final String TOKEN_HEADER = "X-Ingestion-Token";
    private static final String SERVICE_TOKEN = "dev-ingestion-token";

    @Inject
    PanacheProjectRepository projectRepository;

    private String jwt;
    private Project project;

    @BeforeEach
    @Transactional
    void setUp() {
        String email = "events-" + UUID.randomUUID() + "@example.com";
        User user = new User();
        user.email = email;
        user.passwordHash = BcryptUtil.bcryptHash("strong-pass-1234");
        user.active = true;
        user.persist();

        jwt = Jwt.issuer("sentinel-core").audience("sentinel-api")
                .subject(user.id.toString()).upn(email).sign();
        project = projectRepository.save(Project.create("Eventos", user.id, "joapedu/sentinel"));
    }

    private Map<String, Object> event(String type, String externalId, String title, String updatedAt) {
        return Map.of(
                "type", type,
                "externalId", externalId,
                "title", title,
                "author", "joapedu",
                "url", "https://github.com/joapedu/sentinel/x/" + externalId,
                "state", "open",
                "occurredAt", "2026-11-01T10:00:00Z",
                "sourceUpdatedAt", updatedAt);
    }

    @Test
    void rejectsIngestionWithoutValidToken() {
        given().when().get("/api/v1/ingestion/projects").then().statusCode(401);
        given().header(TOKEN_HEADER, "errado").when().get("/api/v1/ingestion/projects").then().statusCode(401);
        given().header(TOKEN_HEADER, "errado").contentType(ContentType.JSON)
                .body(Map.of("events", List.of(event("ISSUE", "1", "t", "2026-11-01T10:00:00Z"))))
                .when().post("/api/v1/ingestion/projects/" + project.getId() + "/events")
                .then().statusCode(401);
    }

    @Test
    void ingestionIsIdempotentAndExposesCursor() {
        Map<String, Object> body = Map.of("events", List.of(
                event("ISSUE", "7", "Escolher banco de dados", "2026-11-02T10:00:00Z"),
                event("PULL_REQUEST", "8", "Adiciona Postgres", "2026-11-03T10:00:00Z")));

        given().header(TOKEN_HEADER, SERVICE_TOKEN).contentType(ContentType.JSON).body(body)
                .when().post("/api/v1/ingestion/projects/" + project.getId() + "/events")
                .then().statusCode(200)
                .body("received", equalTo(2)).body("created", equalTo(2)).body("updated", equalTo(0));

        given().header(TOKEN_HEADER, SERVICE_TOKEN).contentType(ContentType.JSON).body(body)
                .when().post("/api/v1/ingestion/projects/" + project.getId() + "/events")
                .then().statusCode(200)
                .body("created", equalTo(0)).body("updated", equalTo(2));

        given().header(TOKEN_HEADER, SERVICE_TOKEN)
                .when().get("/api/v1/ingestion/projects")
                .then().statusCode(200)
                .body("find { it.projectId == '" + project.getId() + "' }.githubRepo", equalTo("joapedu/sentinel"))
                .body("find { it.projectId == '" + project.getId() + "' }.lastSyncedAt", notNullValue());
    }

    @Test
    void ingestionRejectsInvalidBatchAndUnknownProject() {
        given().header(TOKEN_HEADER, SERVICE_TOKEN).contentType(ContentType.JSON)
                .body(Map.of("events", List.of()))
                .when().post("/api/v1/ingestion/projects/" + project.getId() + "/events")
                .then().statusCode(400);

        given().header(TOKEN_HEADER, SERVICE_TOKEN).contentType(ContentType.JSON)
                .body(Map.of("events", List.of(event("ISSUE", "1", "t", "2026-11-01T10:00:00Z"))))
                .when().post("/api/v1/ingestion/projects/" + UUID.randomUUID() + "/events")
                .then().statusCode(404);
    }

    @Test
    void listsFiltersAndSearchesHistory() {
        given().header(TOKEN_HEADER, SERVICE_TOKEN).contentType(ContentType.JSON)
                .body(Map.of("events", List.of(
                        event("ISSUE", "1", "Escolher banco de dados", "2026-11-02T10:00:00Z"),
                        event("COMMIT", "abc123", "feat: adiciona flyway", "2026-11-02T11:00:00Z"))))
                .when().post("/api/v1/ingestion/projects/" + project.getId() + "/events")
                .then().statusCode(200);

        given().auth().oauth2(jwt)
                .when().get("/api/v1/projects/" + project.getId() + "/events")
                .then().statusCode(200).body("totalElements", equalTo(2));

        given().auth().oauth2(jwt).queryParam("type", "COMMIT")
                .when().get("/api/v1/projects/" + project.getId() + "/events")
                .then().statusCode(200).body("totalElements", equalTo(1)).body("items[0].externalId", equalTo("abc123"));

        given().auth().oauth2(jwt).queryParam("q", "BANCO")
                .when().get("/api/v1/projects/" + project.getId() + "/events")
                .then().statusCode(200).body("totalElements", equalTo(1)).body("items[0].type", equalTo("ISSUE"));

        given().auth().oauth2(jwt).queryParam("type", "INVALIDO")
                .when().get("/api/v1/projects/" + project.getId() + "/events")
                .then().statusCode(400);

        given().when().get("/api/v1/projects/" + project.getId() + "/events").then().statusCode(401);
    }

    @Test
    void createsProjectWithGithubRepoAndValidatesFormat() {
        given().auth().oauth2(jwt).contentType(ContentType.JSON)
                .body(Map.of("name", "Novo", "githubRepo", "owner/repo"))
                .when().post("/api/v1/projects")
                .then().statusCode(201).body("githubRepo", equalTo("owner/repo"));

        given().auth().oauth2(jwt).contentType(ContentType.JSON)
                .body(Map.of("name", "Ruim", "githubRepo", "sem-barra"))
                .when().post("/api/v1/projects")
                .then().statusCode(400);
    }

    @Test
    void linksEventsToDecisionIdempotently() {
        given().header(TOKEN_HEADER, SERVICE_TOKEN).contentType(ContentType.JSON)
                .body(Map.of("events", List.of(event("PULL_REQUEST", "44", "Adota biblioteca X", "2026-11-02T10:00:00Z"))))
                .when().post("/api/v1/ingestion/projects/" + project.getId() + "/events")
                .then().statusCode(200);

        String eventId = given().auth().oauth2(jwt)
                .when().get("/api/v1/projects/" + project.getId() + "/events")
                .then().statusCode(200).extract().path("items[0].id");

        String decisionId = given().auth().oauth2(jwt).contentType(ContentType.JSON)
                .body(Map.of("title", "Usar biblioteca X", "description", "Motivo", "status", "ACCEPTED",
                        "author", "Lucas", "decisionDate", "2026-11-02"))
                .when().post("/api/v1/projects/" + project.getId() + "/decisions")
                .then().statusCode(201).extract().path("id");

        for (int i = 0; i < 2; i++) {
            given().auth().oauth2(jwt).contentType(ContentType.JSON).body(Map.of("eventId", eventId))
                    .when().post("/api/v1/projects/" + project.getId() + "/decisions/" + decisionId + "/events")
                    .then().statusCode(200).body("externalId", equalTo("44"));
        }

        given().auth().oauth2(jwt)
                .when().get("/api/v1/projects/" + project.getId() + "/decisions/" + decisionId + "/events")
                .then().statusCode(200).body("$", hasSize(1)).body("externalId", hasItem("44"));

        given().auth().oauth2(jwt).contentType(ContentType.JSON).body(Map.of("eventId", UUID.randomUUID()))
                .when().post("/api/v1/projects/" + project.getId() + "/decisions/" + decisionId + "/events")
                .then().statusCode(404);
    }
}
