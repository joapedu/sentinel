package com.sentinel.core.support;

import com.sentinel.core.auth.RefreshSession;
import com.sentinel.core.auth.SessionValidator;
import com.sentinel.core.auth.User;
import com.sentinel.core.domain.event.EventState;
import com.sentinel.core.domain.event.EventType;
import com.sentinel.core.domain.event.ProjectEvent;
import com.sentinel.core.domain.event.ProjectEventRepository;
import com.sentinel.core.domain.project.Project;
import com.sentinel.core.domain.project.ProjectRepository;
import com.sentinel.core.domain.repository.CodeRepository;
import com.sentinel.core.domain.repository.CodeRepositoryRepository;
import io.quarkus.elytron.security.common.BcryptUtil;
import io.smallrye.jwt.build.Jwt;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Cria dados de teste no PostgreSQL real (Dev Services), cada método na sua transação.
 * Os tokens carregam o claim {@code sid} de uma sessão válida, como os emitidos pelo login,
 * porque toda requisição autenticada confere a sessão (R8).
 */
@ApplicationScoped
public class TestData {

    @Inject
    ProjectRepository projectRepository;

    @Inject
    CodeRepositoryRepository codeRepositoryRepository;

    @Inject
    ProjectEventRepository eventRepository;

    /** Usuário com email único e senha "strong-pass-1234". */
    @Transactional
    public User user(String prefix) {
        User user = new User();
        user.email = prefix + "-" + UUID.randomUUID() + "@example.com";
        user.passwordHash = BcryptUtil.bcryptHash("strong-pass-1234");
        user.active = true;
        user.persist();
        return user;
    }

    /** Access token assinado com uma sessão nova (claim sid). */
    @Transactional
    public String token(User user) {
        RefreshSession session = new RefreshSession();
        session.user = User.findById(user.id);
        session.tokenHash = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
        session.expiresAt = Instant.now().plus(Duration.ofDays(1));
        session.persist();
        return Jwt.issuer("sentinel-core")
                .audience("sentinel-api")
                .subject(user.id.toString())
                .upn(user.email)
                .claim(SessionValidator.SESSION_CLAIM, session.id.toString())
                .sign();
    }

    public Project project(User owner, String name) {
        return projectRepository.save(Project.create(name + " " + UUID.randomUUID().toString().substring(0, 8), owner.id));
    }

    /** Projeto com o nome exato informado (sem sufixo aleatório). */
    public Project projectNamed(User owner, String name) {
        return projectRepository.save(Project.create(name, owner.id));
    }

    /** Vincula o repositório direto no banco, sem consultar o coletor (para cenários de erro do coletor). */
    public CodeRepository repository(Project project, String fullName) {
        String[] parts = fullName.split("/", 2);
        return codeRepositoryRepository.save(CodeRepository.create(project.getId(), parts[0], parts[1], null));
    }

    public ProjectEvent event(CodeRepository repository, EventType type, String externalId, String title,
                              EventState state, Instant occurredAt) {
        ProjectEvent event = ProjectEvent.create(repository.getId(), type, externalId, title, null, "ana",
                "https://github.com/" + repository.fullName() + "/" + externalId, state, occurredAt, occurredAt);
        eventRepository.upsert(event);
        return eventRepository.search(repository.getProjectId(), repository.getId(), type, null, null, 0, 50)
                .items().stream()
                .filter(e -> e.getExternalId().equals(externalId))
                .findFirst()
                .orElseThrow();
    }
}
