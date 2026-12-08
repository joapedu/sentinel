package com.sentinel.core.adapter.in.rest.decision;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

import com.sentinel.core.auth.User;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.support.TestData;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * As funções principais da Etapa 3 pela API, sobre o PostgreSQL real:
 * C1 buscar_decisoes, C2 ver_contexto_decisao, C3 linha_do_tempo_projeto, C5 eventos_sem_decisao,
 * C6 listar_projetos, A7 registrar_decisao (atômica), A8 vincular_evento e A9 atualizar_decisao.
 */
@QuarkusTest
class DecisionFunctionsTest {

    @Inject
    TestData testData;

    private String jwt;
    private Project project;
    private ProjectEvent issue;
    private ProjectEvent mergedPr;
    private ProjectEvent commit;

    @BeforeEach
    void setUp() {
        User user = testData.user("functions");
        jwt = testData.token(user);
        project = testData.project(user, "Funções");
        CodeRepository repository = testData.repository(project, "o/funcoes");
        Instant now = Instant.now();
        issue = testData.event(repository, EventType.ISSUE, "31", "Consultas lentas no relatório",
                EventState.FECHADO, now.minus(Duration.ofDays(5)));
        mergedPr = testData.event(repository, EventType.PULL_REQUEST, "44", "Adiciona índice no banco",
                EventState.MESCLADO, now.minus(Duration.ofDays(2)));
        commit = testData.event(repository, EventType.COMMIT, "8f31a2", "feat: índice composto",
                null, now.minus(Duration.ofDays(2)));
    }

    private String base() {
        return "/api/v1/projects/" + project.getId();
    }

    private String createDecision(String title, String context, String description, List<UUID> eventIds) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("context", context);
        body.put("description", description);
        body.put("status", "ACCEPTED");
        body.put("author", "Ana");
        body.put("decisionDate", "2026-11-20");
        body.put("eventIds", eventIds);
        return given().auth().oauth2(jwt).contentType(ContentType.JSON).body(body)
                .when().post(base() + "/decisions")
                .then().statusCode(201).extract().path("id");
    }

    @Test
    void a7RegistersDecisionWithLinksAndC2ShowsTheContextByType() {
        String decisionId = createDecision("Criar índice para o relatório",
                "O relatório mensal demorava minutos", "Um índice composto resolve a consulta lenta",
                List.of(issue.getId(), mergedPr.getId(), commit.getId()));

        given().auth().oauth2(jwt).when().get(base() + "/decisions/" + decisionId + "/context")
                .then().statusCode(200)
                .body("decision.context", equalTo("O relatório mensal demorava minutos"))
                .body("totalEvents", equalTo(3))
                .body("events.ISSUE[0].externalId", equalTo("31"))
                .body("events.PULL_REQUEST[0].externalId", equalTo("44"))
                .body("events.COMMIT[0].externalId", equalTo("8f31a2"))
                .body("events.PULL_REQUEST[0].repository", equalTo("o/funcoes"));
    }

    @Test
    void a7IsAtomicWhenAnEventIsInvalid() {
        Map<String, Object> body = new HashMap<>();
        body.put("title", "Decisão que não deve existir");
        body.put("description", "Um dos eventos não pertence ao projeto");
        body.put("status", "PROPOSED");
        body.put("author", "Ana");
        body.put("eventIds", List.of(issue.getId(), UUID.randomUUID()));

        given().auth().oauth2(jwt).contentType(ContentType.JSON).body(body)
                .when().post(base() + "/decisions")
                .then().statusCode(422)
                .body("type", equalTo("urn:sentinel:error:business-rule"))
                .body("invalidParams[0].name", equalTo("eventIds"));

        given().auth().oauth2(jwt).when().get(base() + "/decisions")
                .then().statusCode(200).body("totalElements", equalTo(0));
        given().auth().oauth2(jwt).queryParam("action", "DECISAO_REGISTRADA").when().get(base() + "/timeline")
                .then().statusCode(200).body("totalElements", equalTo(0));

        body.put("eventIds", List.of(issue.getId(), issue.getId()));
        given().auth().oauth2(jwt).contentType(ContentType.JSON).body(body)
                .when().post(base() + "/decisions")
                .then().statusCode(422);
    }

    @Test
    void c1SearchUsesPortugueseStemmingRankingAndEventTypeFilter() {
        String titleMatch = createDecision("Trocar o banco de dados do módulo",
                null, "Precisamos de transações e integridade referencial", List.of(issue.getId()));
        String bodyMatch = createDecision("Adotar Docker Compose",
                null, "Facilita subir os bancos e os serviços localmente", List.of(mergedPr.getId()));
        createDecision("Usar gRPC entre serviços", null, "Contrato tipado e prazo nas chamadas", List.of());

        // "bancos" (plural) encontra "banco": dicionário português. O título pesa mais que a justificativa.
        given().auth().oauth2(jwt).queryParam("q", "bancos").when().get(base() + "/decisions/search")
                .then().statusCode(200)
                .body("totalElements", equalTo(2))
                .body("items[0].id", equalTo(titleMatch))
                .body("items[1].id", equalTo(bodyMatch))
                .body("items[1].snippet", containsString("<mark>"))
                .body("items[0].linkedEvents", equalTo(1));

        // Só decisões ligadas a um PR.
        given().auth().oauth2(jwt).queryParam("q", "bancos").queryParam("eventType", "PULL_REQUEST")
                .when().get(base() + "/decisions/search")
                .then().statusCode(200)
                .body("totalElements", equalTo(1))
                .body("items[0].id", equalTo(bodyMatch));

        given().auth().oauth2(jwt).queryParam("q", "a").when().get(base() + "/decisions/search")
                .then().statusCode(400);
        given().auth().oauth2(jwt).queryParam("q", "banco").queryParam("from", "2026-12-01").queryParam("to", "2026-11-01")
                .when().get(base() + "/decisions/search")
                .then().statusCode(400);
    }

    @Test
    void a9UpdateKeepsTheOldValueInTheTimeline() {
        String decisionId = createDecision("Título original da decisão", null,
                "Justificativa original da decisão", List.of());

        given().auth().oauth2(jwt).contentType(ContentType.JSON)
                .body(Map.of("title", "Título revisado da decisão"))
                .when().patch(base() + "/decisions/" + decisionId)
                .then().statusCode(200)
                .body("title", equalTo("Título revisado da decisão"))
                .body("description", equalTo("Justificativa original da decisão"));

        given().auth().oauth2(jwt).queryParam("action", "DECISAO_ALTERADA").when().get(base() + "/timeline")
                .then().statusCode(200)
                .body("totalElements", equalTo(1))
                .body("items[0].details", containsString("Título original da decisão"));

        given().auth().oauth2(jwt).contentType(ContentType.JSON).body(Map.of())
                .when().patch(base() + "/decisions/" + decisionId)
                .then().statusCode(400);
    }

    @Test
    void c3TimelineListsActionsFromNewestToOldest() {
        String decisionId = createDecision("Decisão para a linha do tempo", null,
                "Justificativa da linha do tempo", List.of(issue.getId()));

        given().auth().oauth2(jwt).when().get(base() + "/timeline")
                .then().statusCode(200)
                .body("items[0].action", equalTo("EVENTO_VINCULADO"))
                .body("items[1].action", equalTo("DECISAO_REGISTRADA"))
                .body("items.action", hasItem("REPOSITORIO_VINCULADO"))
                .body("items.action", hasItem("PROJETO_CRIADO"));

        given().auth().oauth2(jwt).queryParam("action", "INVALIDA").when().get(base() + "/timeline")
                .then().statusCode(400);
        given().auth().oauth2(jwt).when().get(base() + "/decisions/" + decisionId).then().statusCode(200);
    }

    @Test
    void c5ListsMergedPullRequestsWithoutDecisionUntilOneIsLinked() {
        given().auth().oauth2(jwt).queryParam("days", 30).when().get(base() + "/pending-events")
                .then().statusCode(200)
                .body("eventId", hasItem(mergedPr.getId().toString()))
                .body("eventId", not(hasItem(issue.getId().toString())));

        String decisionId = createDecision("Decisão do índice", null, "Explica o PR do índice", List.of());
        given().auth().oauth2(jwt).contentType(ContentType.JSON).body(Map.of("eventId", mergedPr.getId()))
                .when().post(base() + "/decisions/" + decisionId + "/events")
                .then().statusCode(200);

        given().auth().oauth2(jwt).when().get(base() + "/pending-events")
                .then().statusCode(200)
                .body("eventId", not(hasItem(mergedPr.getId().toString())));

        given().auth().oauth2(jwt).queryParam("days", 0).when().get(base() + "/pending-events")
                .then().statusCode(400);
    }

    @Test
    void c6ListsProjectsWithRepositoryAndDecisionCounts() {
        createDecision("Primeira decisão do projeto", null, "Justificativa da primeira", List.of());

        given().auth().oauth2(jwt).when().get("/api/v1/projects/" + project.getId())
                .then().statusCode(200)
                .body("repositoryCount", equalTo(1))
                .body("decisionCount", equalTo(1))
                .body("repositories[0].fullName", equalTo("o/funcoes"));

        given().auth().oauth2(jwt).when().get("/api/v1/projects")
                .then().statusCode(200)
                .body("items.find { it.id == '" + project.getId() + "' }.decisionCount", equalTo(1));
    }
}
