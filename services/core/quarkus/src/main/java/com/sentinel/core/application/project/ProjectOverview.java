package com.sentinel.core.application.project;

import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.repository.CodeRepository;
import java.util.List;

/** C6 — projeto com seus repositórios e a quantidade de decisões. */
public record ProjectOverview(Project project, List<CodeRepository> repositories, long decisionCount) {
    public long repositoryCount() {
        return repositories.size();
    }
}
