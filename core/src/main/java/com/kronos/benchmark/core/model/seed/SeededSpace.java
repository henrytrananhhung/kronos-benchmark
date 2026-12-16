package com.kronos.benchmark.core.model.seed;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * One parking space.
 *
 * @param spaceId the participant's ID with its original JSON type
 */
public record SeededSpace(JsonNode spaceId, int number, ObjectNode data) {

    /** The ID as text, for comparing it with audit and board. */
    public String key() {
        return spaceId.asString();
    }
}
