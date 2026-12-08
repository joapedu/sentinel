package com.sentinel.core.adapter.in.rest.event;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import com.sentinel.core.auth.User;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.support.TestData;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Com o serviço Go fora do ar, só a sincronização falha (503); o restante da API e o health continuam OK. */
@QuarkusTest
@TestProfile(CollectorDownProfile.class)
class ApiWithoutCollectorTest {

    @Inject
    TestData testData;

    private String jwt;
    private Project project;

    @BeforeEach
    void setUp() {
        User user = testData.user("down");
        jwt = testData.token(user);
        project = testData.project(user, "Sem coletor");
        testData.repository(project, "joapedu/sentinel");
    }

    @Test
    void syncAnswers503ButApiAndHealthKeepWorking() {
        given().auth().oauth2(jwt).when().post("/api/v1/projects/" + project.getId() + "/sync")
                .then().statusCode(503)
                .body("type", equalTo("urn:sentinel:error:collector-unavailable"));

        given().auth().oauth2(jwt).when().get("/api/v1/projects/" + project.getId())
                .then().statusCode(200).body("githubRepo", equalTo("joapedu/sentinel"));

        given().auth().oauth2(jwt).when().get("/api/v1/projects/" + project.getId() + "/events")
                .then().statusCode(200).body("totalElements", equalTo(0));

        // A falha ficou registrada no histórico do projeto (FALHA_SINCRONIZACAO).
        given().auth().oauth2(jwt).queryParam("action", "FALHA_SINCRONIZACAO")
                .when().get("/api/v1/projects/" + project.getId() + "/timeline")
                .then().statusCode(200).body("totalElements", equalTo(1));

        // A5 também depende do coletor (confere o repositório no GitHub): 503 sem gravar nada.
        given().auth().oauth2(jwt).contentType(ContentType.JSON).body(Map.of("owner", "owner", "name", "novo"))
                .when().post("/api/v1/projects/" + project.getId() + "/repositories")
                .then().statusCode(503);

        given().when().get("/q/health/ready").then().statusCode(200).body("status", equalTo("UP"));
    }
}
