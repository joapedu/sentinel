package com.sentinel.core.adapter.in.rest.project;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import com.sentinel.core.auth.User;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.support.TestData;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

/** A6 — a trava no banco (repositories.sync_started_at/last_synced_at) impede sincronizar de novo antes do intervalo. */
@QuarkusTest
@TestProfile(SyncLeaseProfile.class)
class SyncLeaseTest {

    @Inject
    TestData testData;

    @Test
    void secondSyncInsideTheMinimumIntervalIsRejected() {
        User user = testData.user("lease");
        String jwt = testData.token(user);
        Project project = testData.project(user, "Trava");
        CodeRepository repository = testData.repository(project, "owner/trava");
        String sync = "/api/v1/projects/" + project.getId() + "/repositories/" + repository.getId() + "/sync";

        given().auth().oauth2(jwt).when().post(sync).then().statusCode(200);
        given().auth().oauth2(jwt).when().post(sync)
                .then().statusCode(409)
                .body("type", equalTo("urn:sentinel:error:sync-in-progress"));

        given().auth().oauth2(jwt).queryParam("action", "REPOSITORIO_SINCRONIZADO")
                .when().get("/api/v1/projects/" + project.getId() + "/timeline")
                .then().statusCode(200).body("totalElements", equalTo(1));
    }
}
