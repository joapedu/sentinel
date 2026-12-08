package com.sentinel.core.domain.decision;

import com.sentinel.core.domain.event.LinkedEvent;
import java.util.List;

/** A decisão com as issues, PRs e commits ligados a ela (C2). */
public record DecisionContext(TechnicalDecision decision, List<LinkedEvent> events) {
}
