package com.sentinel.core.domain.common.exception;

/** O repositório existe, mas é privado; o SENTINEL só trabalha com dados públicos. Vira HTTP 422. */
public class RepositoryPrivateException extends BusinessRuleViolationException {
    public RepositoryPrivateException(String repository) {
        super("repository", "O repositório " + repository + " é privado; vincule um repositório público");
    }
}
