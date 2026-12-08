package com.sentinel.core.adapter.out.persistence.repository;

import com.sentinel.core.adapter.out.persistence.support.SqlValues;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.decision.DecisionSearchResult;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.PendingEvent;
import com.sentinel.core.domain.query.ProjectQueries;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * C1 e C5 — chamam as funções SQL {@code buscar_decisoes} e {@code eventos_sem_decisao}, criadas
 * na migração V4. A lógica de busca fica no banco, perto dos índices que a atendem.
 */
@ApplicationScoped
public class PanacheProjectQueries implements ProjectQueries {

    static final String SEARCH_SQL = """
            SELECT decisao_id, titulo, trecho, data_decisao, eventos_ligados, relevancia, total
              FROM buscar_decisoes(?1, CAST(?2 AS text),
                                   CAST(NULLIF(CAST(?3 AS text), '') AS date),
                                   CAST(NULLIF(CAST(?4 AS text), '') AS date),
                                   NULLIF(CAST(?5 AS text), ''),
                                   CAST(?6 AS integer), CAST(?7 AS integer))
            """;

    static final String PENDING_SQL = """
            SELECT evento_id, repositorio, numero, titulo, autor, data_evento, url
              FROM eventos_sem_decisao(?1, CAST(?2 AS integer))
            """;

    private final EntityManager em;

    @Inject
    public PanacheProjectQueries(EntityManager em) {
        this.em = em;
    }

    @Override
    @SuppressWarnings("unchecked")
    public PageResult<DecisionSearchResult> searchDecisions(UUID projectId, String term, LocalDate from, LocalDate to,
                                                            EventType eventType, int page, int size) {
        List<Object[]> rows = em.createNativeQuery(SEARCH_SQL)
                .setParameter(1, projectId)
                .setParameter(2, term)
                .setParameter(3, SqlValues.optional(from))
                .setParameter(4, SqlValues.optional(to))
                .setParameter(5, SqlValues.optional(eventType))
                .setParameter(6, size)
                .setParameter(7, page * size)
                .getResultList();
        long total = rows.isEmpty() ? 0 : SqlValues.longValue(rows.get(0)[6]);
        List<DecisionSearchResult> items = rows.stream()
                .map(r -> new DecisionSearchResult(
                        SqlValues.uuid(r[0]),
                        SqlValues.string(r[1]),
                        SqlValues.string(r[2]),
                        SqlValues.localDate(r[3]),
                        SqlValues.longValue(r[4]),
                        SqlValues.doubleValue(r[5])))
                .toList();
        return PageResult.of(items, page, size, total);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<PendingEvent> pendingEvents(UUID projectId, int days) {
        List<Object[]> rows = em.createNativeQuery(PENDING_SQL)
                .setParameter(1, projectId)
                .setParameter(2, days)
                .getResultList();
        return rows.stream()
                .map(r -> new PendingEvent(
                        SqlValues.uuid(r[0]),
                        SqlValues.string(r[1]),
                        SqlValues.string(r[2]),
                        SqlValues.string(r[3]),
                        SqlValues.string(r[4]),
                        SqlValues.instant(r[5]),
                        SqlValues.string(r[6])))
                .toList();
    }
}
