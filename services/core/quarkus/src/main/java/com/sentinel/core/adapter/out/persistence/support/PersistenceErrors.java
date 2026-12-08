package com.sentinel.core.adapter.out.persistence.support;

import com.sentinel.core.domain.common.exception.BusinessRuleViolationException;
import com.sentinel.core.domain.common.exception.DuplicateResourceException;
import java.sql.SQLException;
import java.util.Optional;

/**
 * Traduz erros do PostgreSQL (SQLSTATE) em exceções do domínio, para que regras garantidas pelo
 * banco (UNIQUE, CHECK e o trigger de vínculo) cheguem à API com o status HTTP certo.
 */
public final class PersistenceErrors {

    /** unique_violation */
    public static final String UNIQUE_VIOLATION = "23505";
    /** check_violation */
    public static final String CHECK_VIOLATION = "23514";
    /** Código próprio do trigger fn_validar_vinculo_mesmo_projeto (regra R6). */
    public static final String LINK_OTHER_PROJECT = "SN001";

    private PersistenceErrors() {
    }

    /** SQLSTATE do primeiro SQLException na cadeia de causas. */
    public static Optional<String> sqlState(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof SQLException sql && sql.getSQLState() != null) {
                return Optional.of(sql.getSQLState());
            }
            current = current.getCause();
        }
        return Optional.empty();
    }

    /**
     * Converte o erro numa exceção do domínio quando o SQLSTATE é conhecido; senão devolve o original.
     *
     * @param duplicateMessage mensagem para violação de unicidade
     */
    public static RuntimeException translate(RuntimeException error, String duplicateMessage) {
        String state = sqlState(error).orElse("");
        return switch (state) {
            case UNIQUE_VIOLATION -> new DuplicateResourceException(duplicateMessage);
            case LINK_OTHER_PROJECT -> new BusinessRuleViolationException("eventId",
                    "O evento não pertence ao mesmo projeto da decisão");
            case CHECK_VIOLATION -> new BusinessRuleViolationException("body",
                    "Os dados violam uma regra do banco: " + rootMessage(error));
            default -> error;
        };
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage();
    }
}
