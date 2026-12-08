package com.sentinel.core.domain.repository;

import java.time.Instant;

/**
 * Trava de sincronização obtida para um repositório.
 *
 * @param lastSyncedAt fim da última sincronização bem-sucedida; {@code null} na primeira carga
 */
public record SyncLease(Instant lastSyncedAt) {
}
