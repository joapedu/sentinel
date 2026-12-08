package com.sentinel.core.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Chave primária composta de {@code decision_event_links} (E6): (decision_id, event_id). */
@Embeddable
public class DecisionEventLinkId implements Serializable {
    private static final long serialVersionUID = 1L;

    @Column(name = "decision_id", nullable = false)
    public UUID decisionId;

    @Column(name = "event_id", nullable = false)
    public UUID eventId;

    public DecisionEventLinkId() {
    }

    public DecisionEventLinkId(UUID decisionId, UUID eventId) {
        this.decisionId = decisionId;
        this.eventId = eventId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DecisionEventLinkId that)) {
            return false;
        }
        return Objects.equals(decisionId, that.decisionId) && Objects.equals(eventId, that.eventId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(decisionId, eventId);
    }
}
