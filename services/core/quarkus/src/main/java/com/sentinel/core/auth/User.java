package com.sentinel.core.auth;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User extends PanacheEntityBase {
    @Id
    public UUID id;

    @Column(nullable = false, unique = true, length = 320)
    public String email;

    @Column(nullable = false, length = 100)
    public String name;

    @Column(name = "password_hash", nullable = false, length = 100)
    public String passwordHash;

    @Column(nullable = false)
    public boolean active = true;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;

    @PrePersist
    void initialize() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (name == null || name.isBlank()) {
            name = defaultName(email);
        }
    }

    /** Nome padrão quando o cadastro não informa um: a parte do email antes do @ (mínimo 2 caracteres). */
    static String defaultName(String email) {
        String local = email == null ? "" : email.split("@", 2)[0];
        if (local.length() > 100) {
            local = local.substring(0, 100);
        }
        return local.length() < 2 ? (local + "__").substring(0, 2) : local;
    }
}