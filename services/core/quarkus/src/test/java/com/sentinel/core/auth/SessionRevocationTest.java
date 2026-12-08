package com.sentinel.core.auth;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.smallrye.jwt.build.Jwt;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** R8 / C7 — sessões revogadas não continuam autorizando acesso, nem com um access token ainda válido. */
@QuarkusTest
class SessionRevocationTest {

    @Test
    void logoutRevokesTheAccessTokenImmediately() {
        String email = "session-" + UUID.randomUUID() + "@example.com";
        Map<String, String> credentials = Map.of("email", email, "password", "Sentinel-Teste-2026!");

        given().contentType(ContentType.JSON)
                .body(Map.of("email", email, "password", "Sentinel-Teste-2026!", "name", "Ana Teste"))
                .when().post("/api/v1/auth/register")
                .then().statusCode(201).body("user.name", equalTo("Ana Teste"));

        Response login = given().contentType(ContentType.JSON).body(credentials)
                .when().post("/api/v1/auth/login")
                .then().statusCode(200).extract().response();
        String accessToken = login.path("accessToken");
        String refreshToken = login.path("refreshToken");

        given().auth().oauth2(accessToken).when().get("/api/v1/auth/me")
                .then().statusCode(200).body("email", equalTo(email)).body("name", equalTo("Ana Teste"));

        given().contentType(ContentType.JSON).body(Map.of("refreshToken", refreshToken))
                .when().post("/api/v1/auth/logout")
                .then().statusCode(204);

        given().auth().oauth2(accessToken).when().get("/api/v1/auth/me")
                .then().statusCode(401)
                .body("type", equalTo("urn:sentinel:error:session-revoked"));
        given().auth().oauth2(accessToken).when().get("/api/v1/projects")
                .then().statusCode(401);
    }

    @Test
    void registerWithoutNameUsesTheEmailLocalPart() {
        String local = "sem-nome-" + UUID.randomUUID().toString().substring(0, 8);
        given().contentType(ContentType.JSON)
                .body(Map.of("email", local + "@example.com", "password", "Sentinel-Teste-2026!"))
                .when().post("/api/v1/auth/register")
                .then().statusCode(201).body("user.name", equalTo(local));
    }

    @Test
    void tokenWithoutSessionIsRejected() {
        String tokenWithoutSid = Jwt.issuer("sentinel-core").audience("sentinel-api")
                .subject(UUID.randomUUID().toString()).sign();

        given().auth().oauth2(tokenWithoutSid).when().get("/api/v1/projects")
                .then().statusCode(401);
    }
}
