package com.sentinel.core.adapter.in.rest.project;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import com.sentinel.core.auth.User;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.support.TestData;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A5 vincular_repositorio, A6 sincronizar_repositorio e C4 listar_eventos_repositorio pela API. */
@QuarkusTest
class RepositoryResourceTest {

    @Inject
    TestData testData;

    private String jwt;
    private String repositories;

    @BeforeEach
    void setUp() {
        User user = testData.user("repositories");
        jwt = testData.token(user);
        Project project = testData.project(user, "Repositórios");
        repositories = "/api/v1/projects/" + project.getId() + "/repositories";
    }

    private io.restassured.response.ValidatableResponse link(String owner, String name) {
        return given().auth().oauth2(jwt).contentType(ContentType.JSON)
                .body(Map.of("owner", owner, "name", name))
                .when().post(repositories)
                .then();
    }

    @Test
    void a5LinksPublicRepositoryAndRejectsInvalidOnes() {
        link("owner", "publico").statusCode(201)
                .body("fullName", equalTo("owner/publico"))
                .body("url", equalTo("https://github.com/owner/publico"));

        link("OWNER", "PUBLICO").statusCode(409);
        link("owner", "private").statusCode(422).body("type", equalTo("urn:sentinel:error:business-rule"));
        link("owner", "missing").statusCode(404);
        link("dono_invalido", "repo").statusCode(400);

        given().auth().oauth2(jwt).when().get(repositories)
                .then().statusCode(200).body("$", hasSize(1));
    }

    @Test
    void a6SyncsOneRepositoryAndC4ListsItsEventsWithFilters() {
        String repositoryId = link("owner", "eventos").statusCode(201).extract().path("id");

        given().auth().oauth2(jwt).when().post(repositories + "/" + repositoryId + "/sync")
                .then().statusCode(200).body("created", equalTo(3));

        String events = repositories + "/" + repositoryId + "/events";
        given().auth().oauth2(jwt).queryParam("state", "ABERTO").when().get(events)
                .then().statusCode(200).body("totalElements", equalTo(2));
        given().auth().oauth2(jwt).queryParam("type", "COMMIT").when().get(events)
                .then().statusCode(200).body("totalElements", equalTo(1)).body("items[0].state", equalTo(null));
        given().auth().oauth2(jwt).queryParam("state", "RASCUNHO").when().get(events)
                .then().statusCode(400);
        given().auth().oauth2(jwt).queryParam("q", "x").when().get(events)
                .then().statusCode(400);
    }
}
