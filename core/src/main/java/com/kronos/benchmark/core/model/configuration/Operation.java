package com.kronos.benchmark.core.model.configuration;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * One business API of the participant: request template and response rules.
 *
 * @param publicAccess true when it works without a login on purpose. Missing means that it needs one
 */
public record Operation(
        String method,
        String path,
        Map<String, JsonNode> query,
        Map<String, String> headers,
        JsonNode body,
        Correlation correlation,
        List<OutcomeRule> outcomes,
        Board board,
        Boolean publicAccess) {

    public Operation {
        // LinkedHashMap keeps the order of the configuration file.
        query = query == null ? Map.of() : new LinkedHashMap<>(query);
        headers = headers == null ? Map.of() : new LinkedHashMap<>(headers);
        outcomes = outcomes == null ? List.of() : List.copyOf(outcomes);
    }

    /** Whether the configuration says that this API is open on purpose. */
    public boolean isPublic() {
        return Boolean.TRUE.equals(publicAccess);
    }
}
