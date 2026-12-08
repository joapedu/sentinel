package com.sentinel.core.adapter.in.rest.support;

import com.sentinel.core.auth.InvalidCredentialsException;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

/** Extrai o id do usuário autenticado (claim {@code sub}) do token JWT. */
public final class CurrentUser {
    private CurrentUser() {
    }

    public static UUID id(JsonWebToken token) {
        String subject = token != null ? token.getSubject() : null;
        if (subject == null || subject.isBlank()) {
            throw new InvalidCredentialsException();
        }
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException e) {
            throw new InvalidCredentialsException();
        }
    }
}
