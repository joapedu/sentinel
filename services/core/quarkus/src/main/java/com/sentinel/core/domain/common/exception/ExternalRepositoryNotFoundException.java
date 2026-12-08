package com.sentinel.core.domain.common.exception;

/** O repositório não existe na fonte externa ou não é visível com as credenciais do coletor. */
public class ExternalRepositoryNotFoundException extends ResourceNotFoundException {
    public ExternalRepositoryNotFoundException(String repository) {
        super("Repositório não encontrado no GitHub: " + repository);
    }
}
