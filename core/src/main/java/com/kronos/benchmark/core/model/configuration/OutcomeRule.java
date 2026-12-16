package com.kronos.benchmark.core.model.configuration;

import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * One response rule. All conditions must match.
 *
 * @param where       JSON Pointer to allowed value or list of values
 * @param whereHeader header name to allowed value or list of values
 */
public record OutcomeRule(
        Outcome as,
        RejectionReason reason,
        List<Integer> status,
        Map<String, JsonNode> where,
        Map<String, JsonNode> whereHeader) {

    public OutcomeRule {
        status = List.copyOf(status);
        where = where == null ? Map.of() : Map.copyOf(where);
        whereHeader = whereHeader == null ? Map.of() : Map.copyOf(whereHeader);
    }
}
