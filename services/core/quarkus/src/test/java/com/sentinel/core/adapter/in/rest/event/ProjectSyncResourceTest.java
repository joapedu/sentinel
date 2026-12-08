package com.sentinel.core.adapter.in.rest.event;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sentinel.core.auth.User;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.support.TestData;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Fluxo completo com Postgres real (Dev Services) e o cliente gRPC da API falando com um
 * coletor falso ({@link FakeCollectorGrpcService}): sincronizar, consultar o histórico e
 * vincular um evento a uma decisão.
 */
@QuarkusTest
class ProjectSyncResourceTest {

    @Inject
    TestData testData;

    private String jwt;
    private User user;

    @BeforeEach
    void setUp() {
        user = testData.user("sync");
        jwt = testData.token(user);
    }

    private Project project(String repo) {
        Project project = testData.project(user, "Projeto " + repo);
        testData.repository(project, repo);
        return project;
    }

    private String syncPath(Project project) {
        return "/api/v1/projects/" + project.getId() + "/sync";
    }

    @Test
    void syncIsIdempotentAndIncremental() {
        Instant testStart = Instant.now().minusSeconds(1);
        Project project = project(FakeCollectorGrpcService.REPO);

        given().auth().oauth2(jwt).when().post(syncPath(project))
                .then().statusCode(200)
                .body("received", equalTo(3)).body("created", equalTo(3)).body("updated", equalTo(0));

        given().auth().oauth2(jwt).when().post(syncPath(project))
                .then().statusCode(200)
                .body("received", equalTo(3)).body("created", equalTo(0)).body("updated", equalTo(3));

        // A segunda coleta pede só o que mudou desde o fim da primeira (repositories.last_synced_at).
        Instant since = Instant.ofEpochSecond(
                FakeCollectorGrpcService.LAST_REQUESTS.get(FakeCollectorGrpcService.REPO).getSince().getSeconds());
        assertTrue(!since.isBefore(testStart.minusSeconds(1)), "since deveria ser a data da última sincronização: " + since);
    }

    @Test
    void syncedHistoryCanBeListedFilteredAndSearched() {
        Project project = project(FakeCollectorGrpcService.REPO);
        given().auth().oauth2(jwt).when().post(syncPath(project)).then().statusCode(200);

        String events = "/api/v1/projects/" + project.getId() + "/events";
        given().auth().oauth2(jwt).when().get(events)
                .then().statusCode(200).body("totalElements", equalTo(3)).body("items[0].externalId", equalTo("abc123"));

        given().auth().oauth2(jwt).queryParam("type", "COMMIT").when().get(events)
                .then().statusCode(200).body("totalElements", equalTo(1))
                .body("items[0].externalId", equalTo("abc123"))
                .body("items[0].state", equalTo(null));

        given().auth().oauth2(jwt).queryParam("q", "BANCO").when().get(events)
                .then().statusCode(200).body("totalElements", equalTo(1))
                .body("items[0].type", equalTo("ISSUE"))
                .body("items[0].state", equalTo("ABERTO"))
                .body("items[0].description", equalTo("Descrição de Escolher banco de dados"));

        given().auth().oauth2(jwt).queryParam("state", "aberto").when().get(events)
                .then().statusCode(200).body("totalElements", equalTo(2));

        given().auth().oauth2(jwt).queryParam("type", "INVALIDO").when().get(events)
                .then().statusCode(400);

        given().when().get(events).then().statusCode(401);
    }

    @Test
    void linksSyncedEventToDecisionAndRejectsDuplicateLink() {
        Project project = project(FakeCollectorGrpcService.REPO);
        given().auth().oauth2(jwt).when().post(syncPath(project)).then().statusCode(200);

        String eventId = given().auth().oauth2(jwt).queryParam("type", "PULL_REQUEST")
                .when().get("/api/v1/projects/" + project.getId() + "/events")
                .then().statusCode(200).extract().path("items[0].id");

        String decisionId = given().auth().oauth2(jwt).contentType(ContentType.JSON)
                .body(Map.of("title", "Usar biblioteca X", "description", "Motivo registrado da decisão",
                        "status", "ACCEPTED", "author", "Lucas", "decisionDate", "2026-11-02"))
                .when().post("/api/v1/projects/" + project.getId() + "/decisions")
                .then().statusCode(201).extract().path("id");

        String links = "/api/v1/projects/" + project.getId() + "/decisions/" + decisionId + "/events";
        given().auth().oauth2(jwt).contentType(ContentType.JSON).body(Map.of("eventId", eventId))
                .when().post(links)
                .then().statusCode(200).body("externalId", equalTo("44"));

        // A8: o mesmo vínculo não pode repetir (PK composta) → 409.
        given().auth().oauth2(jwt).contentType(ContentType.JSON).body(Map.of("eventId", eventId))
                .when().post(links)
                .then().statusCode(409);

        given().auth().oauth2(jwt).when().get(links)
                .then().statusCode(200).body("$", hasSize(1)).body("externalId", hasItem("44"))
                .body("repository", hasItem(FakeCollectorGrpcService.REPO));

        given().auth().oauth2(jwt).contentType(ContentType.JSON).body(Map.of("eventId", UUID.randomUUID()))
                .when().post(links)
                .then().statusCode(404);
    }

    @Test
    void collectorErrorsBecomeProblemDetails() {
        given().auth().oauth2(jwt).when().post(syncPath(project("owner/missing")))
                .then().statusCode(404).contentType(startsWith("application/problem+json"));

        given().auth().oauth2(jwt).when().post(syncPath(project("owner/invalid")))
                .then().statusCode(422).body("type", equalTo("urn:sentinel:error:invalid-repository"));

        given().auth().oauth2(jwt).when().post(syncPath(project("owner/slow")))
                .then().statusCode(503)
                .header("Retry-After", equalTo("30"))
                .body("type", equalTo("urn:sentinel:error:collector-unavailable"));
    }

    @Test
    void rejectsInvalidSyncRequests() {
        Project withoutRepo = testData.project(user, "Sem repo");
        given().auth().oauth2(jwt).when().post(syncPath(withoutRepo)).then().statusCode(400);

        given().auth().oauth2(jwt).when().post("/api/v1/projects/" + UUID.randomUUID() + "/sync")
                .then().statusCode(404);

        given().when().post(syncPath(project(FakeCollectorGrpcService.REPO))).then().statusCode(401);
    }

    @Test
    void createsProjectWithGithubRepoAndValidatesFormat() {
        given().auth().oauth2(jwt).contentType(ContentType.JSON)
                .body(Map.of("name", "Novo " + UUID.randomUUID(), "githubRepo", "owner/repo"))
                .when().post("/api/v1/projects")
                .then().statusCode(201)
                .body("githubRepo", equalTo("owner/repo"))
                .body("repositoryCount", equalTo(1))
                .body("repositories[0].fullName", equalTo("owner/repo"));

        given().auth().oauth2(jwt).contentType(ContentType.JSON)
                .body(Map.of("name", "Ruim", "githubRepo", "sem-barra"))
                .when().post("/api/v1/projects")
                .then().statusCode(400);

        // Repositório privado: recusado antes de gravar o projeto.
        given().auth().oauth2(jwt).contentType(ContentType.JSON)
                .body(Map.of("name", "Privado " + UUID.randomUUID(), "githubRepo", "owner/private"))
                .when().post("/api/v1/projects")
                .then().statusCode(422);
    }

    @Test
    void openApiDocumentsSyncRouteWithProblemDetails() {
        given().queryParam("format", "json").when().get("/q/openapi")
                .then().statusCode(200)
                .body("paths.'/api/v1/projects/{projectId}/sync'.post.responses.'503'.content.'application/problem+json'"
                        + ".schema.'$ref'", equalTo("#/components/schemas/ProblemDetails"))
                .body("components.schemas.ProblemDetails.type", equalTo("object"));
    }
}
