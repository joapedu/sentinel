package com.sentinel.core.auth;

import jakarta.enterprise.context.ApplicationScoped;
import java.time.Instant;
import java.util.UUID;

/**
 * C7 validar_sessao — a sessão do token (claim {@code sid}) precisa existir, ser do usuário do
 * token, não estar revogada nem expirada, e o usuário precisa estar ativo (R8).
 * A busca usa a chave primária de {@code refresh_sessions}.
 */
@ApplicationScoped
public class SessionValidator {

    public static final String SESSION_CLAIM = "sid";

    public boolean isActive(String sessionId, String subject) {
        if (sessionId == null || subject == null) {
            return false;
        }
        UUID sid;
        UUID userId;
        try {
            sid = UUID.fromString(sessionId);
            userId = UUID.fromString(subject);
        } catch (IllegalArgumentException e) {
            return false;
        }
        RefreshSession session = RefreshSession.find("from RefreshSession s join fetch s.user u where s.id = ?1 and u.id = ?2", sid, userId)
                .firstResult();
        return session != null && session.isUsable(Instant.now());
    }
}
