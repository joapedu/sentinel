package com.sentinel.core.domain.repository;

/** Totais de uma sincronização, gravados no histórico (REPOSITORIO_SINCRONIZADO). */
public record SyncSummary(int received, int inserted, int updated, int discarded) {
}
