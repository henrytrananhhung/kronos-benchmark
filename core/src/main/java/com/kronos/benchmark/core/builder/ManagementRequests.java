package com.kronos.benchmark.core.builder;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/** Bodies of the audit and cleanup requests. Their format is the same for every application. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ManagementRequests {

    private static final int PAGE_SIZE = 1_000;

    /** @param cursor place to continue, or null for the first page */
    public static ObjectNode audit(String runId, String batchId, String section, String cursor) {
        return JsonNodeFactory.instance.objectNode()
                .put("runId", runId)
                .put("batchId", batchId)
                .put("section", section)
                .put("cursor", cursor)
                .put("limit", PAGE_SIZE);
    }

    public static ObjectNode cleanup(String runId, String batchId) {
        return JsonNodeFactory.instance.objectNode().put("runId", runId).put("batchId", batchId);
    }
}
