package com.sentinel.core.domain.history;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/** Ações registradas no histórico do projeto (E7, R7). */
public enum HistoryAction {
    PROJETO_CRIADO,
    REPOSITORIO_VINCULADO,
    REPOSITORIO_SINCRONIZADO,
    FALHA_SINCRONIZACAO,
    DECISAO_REGISTRADA,
    DECISAO_ALTERADA,
    EVENTO_VINCULADO;

    /** Converte "A,B" (ou vazio) num conjunto de ações; vazio significa todas. */
    public static Set<HistoryAction> parseList(String value) {
        Set<HistoryAction> actions = EnumSet.noneOf(HistoryAction.class);
        if (value == null || value.isBlank()) {
            return actions;
        }
        for (String part : value.split(",")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                actions.add(HistoryAction.valueOf(trimmed.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Ação de histórico inválida: " + trimmed);
            }
        }
        return actions;
    }
}
