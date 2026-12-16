package com.kronos.benchmark.core.model.configuration;

import java.util.Map;
import tools.jackson.databind.JsonNode;

/** How to read the parking board from the answer of the spaces operation. */
public record Board(String items, String spaceId, Map<String, JsonNode> reservedWhen) {

    public Board {
        reservedWhen = Map.copyOf(reservedWhen);
    }
}
