package com.sentinel.core.adapter.in.rest.project;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;

import com.sentinel.core.auth.User;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.support.TestData;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
class ProjectResourceTest {

    @Inject
    TestData testData;

    private String token;
    private Project project;

    @BeforeEach
    void setUp() {
        User user = testData.user("project-test");
        token = testData.token(user);
        project = testData.project(user, "Sentinel Core Test");
    }

    @Test
    void listsProjectsWithPaginationAndAuthentication() {
        given()
                .header("Authorization", "Bearer " + token)
                .queryParam("page", 0)
                .queryParam("size", 10)
                .when()
                .get("/api/v1/projects")
                .then()
                .statusCode(200)
                .contentType(ContentType.JSON)
                .body("items.size()", greaterThanOrEqualTo(1))
                .body("page", equalTo(0))
                .body("size", equalTo(10));
    }

    @Test
    void getsProjectById() {
        given()
                .header("Authorization", "Bearer " + token)
                .when()
                .get("/api/v1/projects/" + project.getId())
                .then()
                .statusCode(200)
                .contentType(ContentType.JSON)
                .body("id", equalTo(project.getId().toString()))
                .body("name", equalTo(project.getName()));
    }

    @Test
    void returns404WhenProjectDoesNotExist() {
        given()
                .header("Authorization", "Bearer " + token)
                .accept("application/problem+json, application/json")
                .when()
                .get("/api/v1/projects/" + UUID.randomUUID())
                .then()
                .statusCode(404)
                .contentType(org.hamcrest.Matchers.startsWith("application/problem+json"))
                .body("title", equalTo("Not Found"))
                .body("status", equalTo(404));
    }

    @Test
    void returns401WhenNoTokenProvided() {
        given()
                .when()
                .get("/api/v1/projects")
                .then()
                .statusCode(401);
    }

    @Test
    void createsProjectWithDescriptionAndRejectsDuplicateName() {
        String name = "Projeto único " + UUID.randomUUID().toString().substring(0, 8);
        given().header("Authorization", "Bearer " + token)
                .contentType(ContentType.JSON)
                .body(Map.of("name", name, "description", "Memória técnica"))
                .when().post("/api/v1/projects")
                .then().statusCode(201)
                .body("description", equalTo("Memória técnica"))
                .body("repositoryCount", equalTo(0))
                .body("decisionCount", equalTo(0));

        given().header("Authorization", "Bearer " + token)
                .contentType(ContentType.JSON)
                .body(Map.of("name", name.toUpperCase()))
                .when().post("/api/v1/projects")
                .then().statusCode(409)
                .body("type", equalTo("urn:sentinel:error:conflict"));
    }
}
