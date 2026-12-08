package com.sentinel.core.adapter.in.rest.event;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import com.sentinel.core.adapter.out.persistence.repository.PanacheProjectRepository;
import com.sentinel.core.auth.User;
import com.sentinel.core.domain.project.Project;
import io.quarkus.elytron.security.common.BcryptUtil;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.smallrye.jwt.build.Jwt;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Com o serviço Go fora do ar, só a sincronização falha (503); o restante da API e o health continuam OK. */
@QuarkusTest
@TestProfile(CollectorDownProfile.class)
class ApiWithoutCollectorTest {

    @Inject
    PanacheProjectRepository projectRepository;

    private String jwt;
    private Project project;

    @BeforeEach
    @Transactional
    void setUp() {
        String email = "down-" + UUID.randomUUID() + "@example.com";
        User user = new User();
        user.email = email;
        user.passwordHash = BcryptUtil.bcryptHash("strong-pass-1234");
        user.active = true;
        user.persist();
        jwt = Jwt.issuer("sentinel-core").audience("sentinel-api")
                .subject(user.id.toString()).upn(email).sign();
        project = projectRepository.save(Project.create("Sem coletor", user.id, "joapedu/sentinel"));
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

        given().when().get("/q/health/ready").then().statusCode(200).body("status", equalTo("UP"));
    }
}
