package com.sentinel.core.adapter.in.rest.security;

import com.sentinel.core.adapter.in.rest.problem.ProblemDetails;
import com.sentinel.core.auth.SessionValidator;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Inject;
import jakarta.json.JsonString;
import jakarta.ws.rs.core.Response;
import java.util.Optional;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

/**
 * R8 — em toda requisição autenticada, confere se a sessão do token ainda vale (C7).
 * Depois do logout (sessão revogada), o mesmo access token passa a receber 401.
 *
 * <p>Roda na thread de trabalho do endpoint (filtros não marcados como nonBlocking), então a
 * consulta ao banco não bloqueia o event loop.
 */
public class SessionValidationFilter {

    @Inject
    SecurityIdentity identity;

    @Inject
    SessionValidator sessionValidator;

    @ServerRequestFilter
    public Optional<Response> validateSession() {
        if (identity == null || identity.isAnonymous() || !(identity.getPrincipal() instanceof JsonWebToken jwt)) {
            return Optional.empty();
        }
        if (sessionValidator.isActive(claimAsString(jwt.getClaim(SessionValidator.SESSION_CLAIM)), jwt.getSubject())) {
            return Optional.empty();
        }
        ProblemDetails problem = ProblemDetails.of(
                "urn:sentinel:error:session-revoked",
                "Unauthorized",
                Response.Status.UNAUTHORIZED.getStatusCode(),
                "Sessão encerrada ou expirada. Faça login novamente.");
        return Optional.of(Response.status(Response.Status.UNAUTHORIZED)
                .type(ProblemDetails.MEDIA_TYPE)
                .entity(problem)
                .build());
    }

    private static String claimAsString(Object claim) {
        if (claim == null) {
            return null;
        }
        return claim instanceof JsonString json ? json.getString() : claim.toString();
    }
}
