package com.sentinel.core.domain.event;

public enum EventType {
    ISSUE,
    PULL_REQUEST,
    COMMIT;

    public static EventType fromString(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return EventType.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Tipo de evento inválido: " + value + ". Use ISSUE, PULL_REQUEST ou COMMIT.");
        }
    }
}
