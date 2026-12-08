package com.sentinel.core.adapter.in.rest.event;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.sentinel.core.adapter.out.persistence.repository.PanacheProjectRepository;
import com.sentinel.core.auth.User;
import com.sentinel.core.domain.project.Project;
import io.quarkus.elytron.security.common.BcryptUtil;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.smallrye.jwt.build.Jwt;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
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
    PanacheProjectRepository projectRepository;

    private String jwt;
    private UUID userId;

    @BeforeEach
    @Transactional
    void setUp() {
        String email = "sync-" + UUID.randomUUID() + "@example.com";
        User user = new User();
        user.email = email;
        user.passwordHash = BcryptUtil.bcryptHash("strong-pass-1234");
        user.active = true;
        user.persist();
        userId = user.id;
        jwt = Jwt.issuer("sentinel-core").audience("sentinel-api")
                .subject(user.id.toString()).upn(email).sign();
    }

    private Project project(String repo) {
        return projectRepository.save(Project.create("Projeto " + repo, userId, repo));
    }

    private String syncPath(Project project) {
        return "/api/v1/projects/" + project.getId() + "/sync";
    }

    @Test
    void syncIsIdempotentAndIncremental() {
        Project project = project(FakeCollectorGrpcService.REPO);

        given().auth().oauth2(jwt).when().post(syncPath(project))
                .then().statusCode(200)
                .body("received", equalTo(3)).body("created", equalTo(3)).body("updated", equalTo(0));

        given().auth().oauth2(jwt).when().post(syncPath(project))
                .then().statusCode(200)
                .body("received", equalTo(3)).body("created", equalTo(0)).body("updated", equalTo(3));

        // A segunda coleta pede só o que mudou desde o último evento conhecido.
        Instant since = Instant.ofEpochSecond(
                FakeCollectorGrpcService.LAST_REQUESTS.get(FakeCollectorGrpcService.REPO).getSince().getSeconds());
        assertEquals(Instant.parse("2026-11-04T10:00:00Z"), since);
    }

    @Test
    void syncedHistoryCanBeListedFilteredAndSearched() {
        Project project = project(FakeCollectorGrpcService.REPO);
        given().auth().oauth2(jwt).when().post(syncPath(project)).then().statusCode(200);

        String events = "/api/v1/projects/" + project.getId() + "/events";
        given().auth().oauth2(jwt).when().get(events)
                .then().statusCode(200).body("totalElements", equalTo(3)).body("items[0].externalId", equalTo("abc123"));

        given().auth().oauth2(jwt).queryParam("type", "COMMIT").when().get(events)
                .then().statusCode(200).body("totalElements", equalTo(1)).body("items[0].externalId", equalTo("abc123"));

        given().auth().oauth2(jwt).queryParam("q", "BANCO").when().get(events)
                .then().statusCode(200).body("totalElements", equalTo(1)).body("items[0].type", equalTo("ISSUE"));

        given().auth().oauth2(jwt).queryParam("type", "INVALIDO").when().get(events)
                .then().statusCode(400);

        given().when().get(events).then().statusCode(401);
    }

    @Test
    void linksSyncedEventToDecisionIdempotently() {
        Project project = project(FakeCollectorGrpcService.REPO);
        given().auth().oauth2(jwt).when().post(syncPath(project)).then().statusCode(200);

        String eventId = given().auth().oauth2(jwt).queryParam("type", "PULL_REQUEST")
                .when().get("/api/v1/projects/" + project.getId() + "/events")
                .then().statusCode(200).extract().path("items[0].id");

        String decisionId = given().auth().oauth2(jwt).contentType(ContentType.JSON)
                .body(Map.of("title", "Usar biblioteca X", "description", "Motivo", "status", "ACCEPTED",
                        "author", "Lucas", "decisionDate", "2026-11-02"))
                .when().post("/api/v1/projects/" + project.getId() + "/decisions")
                .then().statusCode(201).extract().path("id");

        String links = "/api/v1/projects/" + project.getId() + "/decisions/" + decisionId + "/events";
        for (int i = 0; i < 2; i++) {
            given().auth().oauth2(jwt).contentType(ContentType.JSON).body(Map.of("eventId", eventId))
                    .when().post(links)
                    .then().statusCode(200).body("externalId", equalTo("44"));
        }

        given().auth().oauth2(jwt).when().get(links)
                .then().statusCode(200).body("$", hasSize(1)).body("externalId", hasItem("44"));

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
        Project withoutRepo = projectRepository.save(Project.create("Sem repo", userId));
        given().auth().oauth2(jwt).when().post(syncPath(withoutRepo)).then().statusCode(400);

        given().auth().oauth2(jwt).when().post("/api/v1/projects/" + UUID.randomUUID() + "/sync")
                .then().statusCode(404);

        given().when().post(syncPath(project(FakeCollectorGrpcService.REPO))).then().statusCode(401);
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
    void openApiDocumentsSyncRouteWithProblemDetails() {
        given().queryParam("format", "json").when().get("/q/openapi")
                .then().statusCode(200)
                .body("paths.'/api/v1/projects/{projectId}/sync'.post.responses.'503'.content.'application/problem+json'"
                        + ".schema.'$ref'", equalTo("#/components/schemas/ProblemDetails"))
                .body("components.schemas.ProblemDetails.type", equalTo("object"));
    }
}
