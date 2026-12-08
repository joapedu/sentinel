package com.sentinel.core.adapter.out.persistence.repository;

import com.sentinel.core.adapter.out.persistence.support.SqlValues;
import com.sentinel.core.domain.common.PageResult;
import com.sentinel.core.domain.history.HistoryAction;
import com.sentinel.core.domain.history.HistoryEntry;
import com.sentinel.core.domain.history.ProjectHistoryRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * C3 — leitura da tabela {@code project_history} (E7). As linhas são escritas pelos triggers
 * da V4 e pela sincronização; aqui só se lê, por SQL nativo (a coluna {@code details} é JSONB).
 */
@ApplicationScoped
public class PanacheProjectHistoryRepository implements ProjectHistoryRepository {

    static final String TIMELINE_SQL = """
            SELECT h.id, h.action, h.description, h.details::text, h.created_at, count(*) OVER () AS total
              FROM project_history h
             WHERE h.project_id = ?1
               AND (NULLIF(CAST(?2 AS text), '') IS NULL OR h.created_at >= CAST(NULLIF(CAST(?2 AS text), '') AS timestamptz))
               AND (NULLIF(CAST(?3 AS text), '') IS NULL OR h.created_at <  CAST(NULLIF(CAST(?3 AS text), '') AS timestamptz))
               AND (NULLIF(CAST(?4 AS text), '') IS NULL OR h.action = ANY (string_to_array(CAST(?4 AS text), ',')))
             ORDER BY h.created_at DESC, h.id
             LIMIT ?5 OFFSET ?6
            """;

    private final EntityManager em;

    @Inject
    public PanacheProjectHistoryRepository(EntityManager em) {
        this.em = em;
    }

    @Override
    @SuppressWarnings("unchecked")
    public PageResult<HistoryEntry> findByProject(UUID projectId, Instant from, Instant to,
                                                  Set<HistoryAction> actions, int page, int size) {
        String actionList = actions == null || actions.isEmpty() ? null
                : actions.stream().map(Enum::name).collect(Collectors.joining(","));
        List<Object[]> rows = em.createNativeQuery(TIMELINE_SQL)
                .setParameter(1, projectId)
                .setParameter(2, SqlValues.optional(from))
                .setParameter(3, SqlValues.optional(to))
                .setParameter(4, SqlValues.optional(actionList))
                .setParameter(5, size)
                .setParameter(6, page * size)
                .getResultList();
        long total = rows.isEmpty() ? 0 : SqlValues.longValue(rows.get(0)[5]);
        List<HistoryEntry> items = rows.stream()
                .map(r -> new HistoryEntry(
                        SqlValues.uuid(r[0]),
                        projectId,
                        HistoryAction.valueOf(SqlValues.string(r[1])),
                        SqlValues.string(r[2]),
                        SqlValues.string(r[3]),
                        SqlValues.instant(r[4])))
                .toList();
        return PageResult.of(items, page, size, total);
    }
}
