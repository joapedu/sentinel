package com.sentinel.core.domain.repository;

/** Dados de um repositório como a fonte externa (GitHub) os informa. */
public record RepositoryInfo(String fullName, String htmlUrl, boolean privateRepository, String defaultBranch) {

    public String owner() {
        int slash = fullName.indexOf('/');
        return slash < 0 ? fullName : fullName.substring(0, slash);
    }

    public String name() {
        int slash = fullName.indexOf('/');
        return slash < 0 ? fullName : fullName.substring(slash + 1);
    }
}
