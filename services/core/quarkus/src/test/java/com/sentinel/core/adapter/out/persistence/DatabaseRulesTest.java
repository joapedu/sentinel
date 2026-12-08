package com.sentinel.core.adapter.out.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sentinel.core.adapter.out.persistence.support.PersistenceErrors;
import com.sentinel.core.auth.User;
import com.sentinel.core.domain.common.exception.BusinessRuleViolationException;
import com.sentinel.core.domain.common.exception.DuplicateResourceException;
import com.sentinel.core.domain.decision.DecisionStatus;
import com.sentinel.core.domain.decision.TechnicalDecision;
import com.sentinel.core.domain.decision.TechnicalDecisionRepository;
import com.sentinel.core.domain.event.DecisionEventLinkRepository;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.history.HistoryAction;
import com.sentinel.core.domain.history.HistoryEntry;
import com.sentinel.core.domain.history.ProjectHistoryRepository;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.domain.repository.CodeRepositoryRepository;
import com.sentinel.core.support.TestData;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Regras implementadas NO BANCO pela migração V4, verificadas contra o PostgreSQL real:
 * triggers de histórico (R7), trigger de vínculo no mesmo projeto (R6, SQLSTATE SN001),
 * CHECKs de tipo/estado do evento (R4) e unicidades (A4, A5).
 */
@QuarkusTest
class DatabaseRulesTest {

    @Inject
    TestData testData;

    @Inject
    EntityManager em;

    @Inject
    TechnicalDecisionRepository decisionRepository;

    @Inject
    DecisionEventLinkRepository linkRepository;

    @Inject
    CodeRepositoryRepository codeRepositoryRepository;

    @Inject
    ProjectHistoryRepository historyRepository;

    private User user;
    private Project project;
    private CodeRepository repository;

    @BeforeEach
    void setUp() {
        user = testData.user("db-rules");
        project = testData.project(user, "Regras do banco");
        repository = testData.repository(project, "o/regras");
    }

    private List<HistoryEntry> history(Project p, HistoryAction action) {
        return historyRepository.findByProject(p.getId(), null, null, Set.of(action), 0, 50).items();
    }

    private TechnicalDecision decision(Project p, String title) {
        return decisionRepository.save(TechnicalDecision.create(p.getId(), title, "Contexto original",
                "Justificativa original da decisão", DecisionStatus.ACCEPTED, "Ana", LocalDate.of(2026, 11, 1)));
    }

    @Test
    void triggersRecordEveryProjectActionInTheSameTransaction() {
        assertEquals(1, history(project, HistoryAction.PROJETO_CRIADO).size());
        assertEquals(1, history(project, HistoryAction.REPOSITORIO_VINCULADO).size());

        TechnicalDecision decision = decision(project, "Adotar PostgreSQL");
        assertEquals(1, history(project, HistoryAction.DECISAO_REGISTRADA).size());

        ProjectEvent event = testData.event(repository, EventType.ISSUE, "1", "Issue", EventState.ABERTO, Instant.now());
        linkRepository.link(decision.getId(), event.getId());
        assertEquals(1, history(project, HistoryAction.EVENTO_VINCULADO).size());

        decisionRepository.updateContent(decision.getId(), project.getId(), "Adotar PostgreSQL 16", null, null);
        List<HistoryEntry> changes = history(project, HistoryAction.DECISAO_ALTERADA);
        assertEquals(1, changes.size());
        assertTrue(changes.get(0).details().contains("\"title\": \"Adotar PostgreSQL\""),
                "o histórico guarda o valor ANTIGO: " + changes.get(0).details());

        // Atualização que não muda título, contexto nem justificativa não gera histórico.
        decisionRepository.updateContent(decision.getId(), project.getId(), "Adotar PostgreSQL 16", null, null);
        assertEquals(1, history(project, HistoryAction.DECISAO_ALTERADA).size());
    }

    @Test
    void linkTriggerRejectsEventFromAnotherProject() {
        Project other = testData.project(user, "Outro projeto");
        CodeRepository otherRepository = testData.repository(other, "o/outro");
        ProjectEvent foreignEvent = testData.event(otherRepository, EventType.ISSUE, "9", "Issue alheia",
                EventState.ABERTO, Instant.now());
        TechnicalDecision decision = decision(project, "Decisão local");

        // Pela porta de domínio: SN001 vira BusinessRuleViolationException (HTTP 422).
        assertThrows(BusinessRuleViolationException.class, () -> linkRepository.link(decision.getId(), foreignEvent.getId()));

        // Direto no SQL: o próprio banco recusa, com o código próprio SN001.
        RuntimeException error = assertThrows(RuntimeException.class, () -> QuarkusTransaction.requiringNew().run(() ->
                em.createNativeQuery("INSERT INTO decision_event_links (decision_id, event_id, created_at) VALUES (?1, ?2, now())")
                        .setParameter(1, decision.getId())
                        .setParameter(2, foreignEvent.getId())
                        .executeUpdate()));
        assertEquals(PersistenceErrors.LINK_OTHER_PROJECT, PersistenceErrors.sqlState(error).orElse(""));
        assertEquals(0, history(project, HistoryAction.EVENTO_VINCULADO).size());
    }

    @Test
    void checkConstraintsEnforceEventTypeAndState() {
        String insert = "INSERT INTO project_events (id, repository_id, type, external_id, title, state, occurred_at,"
                + " source_updated_at, created_at) VALUES (?1, ?2, ?3, ?4, 't', ?5, now(), now(), now())";

        RuntimeException commitWithState = assertThrows(RuntimeException.class, () -> QuarkusTransaction.requiringNew().run(() ->
                em.createNativeQuery(insert).setParameter(1, UUID.randomUUID()).setParameter(2, repository.getId())
                        .setParameter(3, "COMMIT").setParameter(4, "c1").setParameter(5, "ABERTO").executeUpdate()));
        assertEquals(PersistenceErrors.CHECK_VIOLATION, PersistenceErrors.sqlState(commitWithState).orElse(""));

        RuntimeException mergedIssue = assertThrows(RuntimeException.class, () -> QuarkusTransaction.requiringNew().run(() ->
                em.createNativeQuery(insert).setParameter(1, UUID.randomUUID()).setParameter(2, repository.getId())
                        .setParameter(3, "ISSUE").setParameter(4, "i1").setParameter(5, "MESCLADO").executeUpdate()));
        assertEquals(PersistenceErrors.CHECK_VIOLATION, PersistenceErrors.sqlState(mergedIssue).orElse(""));
    }

    @Test
    void uniqueIndexesRejectDuplicates() {
        // Mesmo repositório no mesmo projeto, com outra caixa: índice único (project_id, lower(owner), lower(name)).
        assertThrows(DuplicateResourceException.class, () ->
                codeRepositoryRepository.save(CodeRepository.create(project.getId(), "O", "REGRAS", null)));

        // Mesmo nome de projeto para o mesmo dono, com outra caixa: índice único (owner_id, lower(name)).
        assertThrows(DuplicateResourceException.class, () ->
                testData.projectNamed(user, project.getName().toUpperCase()));
    }
}
