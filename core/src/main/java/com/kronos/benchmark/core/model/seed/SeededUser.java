package com.kronos.benchmark.core.model.seed;

import java.util.Map;
import tools.jackson.databind.node.ObjectNode;

/**
 * One test user in the normalized Kronos form.
 *
 * @param headers complete login headers. Confidential: never log or store them outside protected memory.
 * @param data    values for request templates
 */
public record SeededUser(String userId, Map<String, String> headers, ObjectNode data, long initialBalanceMinor) {

    public SeededUser {
        headers = Map.copyOf(headers);
    }

    /** Leaves out header values, so that logging a user cannot leak login data. */
    @Override
    public String toString() {
        return "SeededUser[userId=" + userId + ", headers=" + headers.keySet() + "]";
    }
}
