package com.sentinel.core.domain.event;

import java.util.Locale;

/** Estado de uma issue ou PR (commits não têm estado). Vocabulário da Entrega 2. */
public enum EventState {
    ABERTO,
    FECHADO,
    MESCLADO;

    /** Converte o estado vindo do GitHub ("open", "closed", "merged"); aceita também os nomes do enum. */
    public static EventState fromSource(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "open", "aberto" -> ABERTO;
            case "closed", "fechado" -> FECHADO;
            case "merged", "mesclado" -> MESCLADO;
            default -> null;
        };
    }

    /** Converte o filtro da API; lança erro de validação para valores desconhecidos. */
    public static EventState fromFilter(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        EventState state = fromSource(value);
        if (state == null) {
            throw new IllegalArgumentException("Estado inválido: " + value + ". Use ABERTO, FECHADO ou MESCLADO.");
        }
        return state;
    }
}
